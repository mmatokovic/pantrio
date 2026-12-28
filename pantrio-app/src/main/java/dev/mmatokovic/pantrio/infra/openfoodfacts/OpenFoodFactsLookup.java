package dev.mmatokovic.pantrio.infra.openfoodfacts;

import dev.mmatokovic.pantrio.domain.exception.NoSuchElementFoundException;
import dev.mmatokovic.pantrio.domain.product.Product;
import dev.mmatokovic.pantrio.domain.product.ProductLookupException;
import dev.mmatokovic.pantrio.domain.product.ProductLookupException.ReasonEnum;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.resilience.annotation.ConcurrencyLimit;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.resilience.retry.MethodRetryPredicate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.lang.reflect.Method;

@Component
@RequiredArgsConstructor
class OpenFoodFactsLookup {

    private static final String PRODUCT_FIELDS = "product_name,product_quantity,product_quantity_unit,image_url,code";

    private final RestClient openFoodFactsClient;
    private final OpenFoodFactsMapper openFoodFactsMapper;

    @Retryable(
        includes = ProductLookupException.class,
        predicate = RetryableLookupFailure.class,
        delay = 1500,
        multiplier = 1.5,
        maxDelay = 3500,
        jitter = 500,
        maxRetries = 2
    )
    @ConcurrencyLimit(limit = 5, policy = ConcurrencyLimit.ThrottlePolicy.REJECT)
    public Product getProductByBarcode(String barcode) {
        var response = fetchProduct(barcode);
        if (response != null && Integer.valueOf(0).equals(response.status())) {
            throw new NoSuchElementFoundException("Product " + barcode + " not found");
        }
        if (response == null || !Integer.valueOf(1).equals(response.status()) || response.product() == null) {
            throw new ProductLookupException(ReasonEnum.PROVIDER_FAILURE, "Incomplete response from OpenFoodFacts");
        }
        return openFoodFactsMapper.toDomain(response);
    }

    private @Nullable OpenFoodFactsProductResponse fetchProduct(String barcode) {
        try {
            return openFoodFactsClient.get()
                .uri("/product/{barcode}?fields={fields}", barcode, PRODUCT_FIELDS)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .onStatus(
                    status -> status.is3xxRedirection(),
                    (clientRequest, clientResponse) -> {
                        throw new ProductLookupException(ReasonEnum.UNEXPECTED, "Unexpected OpenFoodFacts redirect");
                    })
                .onStatus(
                    status -> status == HttpStatus.NOT_FOUND,
                    (clientRequest, clientResponse) -> {
                        throw new NoSuchElementFoundException("Product " + barcode + " not found");
                    })
                .onStatus(
                    status -> status == HttpStatus.TOO_MANY_REQUESTS,
                    (clientRequest, clientResponse) -> {
                        throw new ProductLookupException(ReasonEnum.PROVIDER_FAILURE, "Rate limited by OpenFoodFacts");
                    })
                .body(OpenFoodFactsProductResponse.class);
        } catch (HttpServerErrorException _) {
            // HTTP exceptions can embed the URL and provider body; batch can log the typed failure.
            throw new ProductLookupException(ReasonEnum.PROVIDER_FAILURE, "OpenFoodFacts request failed");
        } catch (ResourceAccessException _) {
            throw new ProductLookupException(ReasonEnum.UNREACHABLE, "OpenFoodFacts could not be reached");
        } catch (RestClientException _) {
            throw new ProductLookupException(ReasonEnum.UNEXPECTED, "Unexpected OpenFoodFacts response");
        }
    }

    static final class RetryableLookupFailure implements MethodRetryPredicate {

        @Override
        public boolean shouldRetry(Method method, Throwable throwable) {
            return throwable instanceof ProductLookupException ex
                && (ex.reason() == ReasonEnum.PROVIDER_FAILURE || ex.reason() == ReasonEnum.UNREACHABLE);
        }
    }
}
