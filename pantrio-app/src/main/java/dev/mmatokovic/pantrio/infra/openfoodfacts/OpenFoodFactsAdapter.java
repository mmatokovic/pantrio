package dev.mmatokovic.pantrio.infra.openfoodfacts;

import dev.mmatokovic.pantrio.domain.product.Product;
import dev.mmatokovic.pantrio.domain.product.ProductLookupException;
import dev.mmatokovic.pantrio.domain.product.ProductLookupException.ReasonEnum;
import dev.mmatokovic.pantrio.domain.product.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.resilience.InvocationRejectedException;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class OpenFoodFactsAdapter implements ProductRepository {

    private final OpenFoodFactsLookup openFoodFactsLookup;

    @Override
    public Product getProductByBarcode(String barcode) {
        try {
            return openFoodFactsLookup.getProductByBarcode(barcode);
        } catch (InvocationRejectedException ex) {
            throw new ProductLookupException(ReasonEnum.CAPACITY, "OpenFoodFacts concurrency limit reached", ex);
        }
    }
}
