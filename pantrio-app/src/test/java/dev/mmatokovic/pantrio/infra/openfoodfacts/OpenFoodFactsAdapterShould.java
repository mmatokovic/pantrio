package dev.mmatokovic.pantrio.infra.openfoodfacts;

import dev.mmatokovic.pantrio.domain.product.ProductLookupException;
import dev.mmatokovic.pantrio.domain.product.ProductLookupException.ReasonEnum;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.resilience.InvocationRejectedException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenFoodFactsAdapterShould {

    @Mock
    private OpenFoodFactsLookup openFoodFactsLookup;

    @InjectMocks
    private OpenFoodFactsAdapter openFoodFactsAdapter;

    @Test
    void getProductByBarcode_translateCapacityRejectionOutsideLookupProxy() {
        var rejection = new InvocationRejectedException("Concurrency limit reached", openFoodFactsLookup);
        when(openFoodFactsLookup.getProductByBarcode("737628064502")).thenThrow(rejection);

        assertThatExceptionOfType(ProductLookupException.class)
            .isThrownBy(() -> openFoodFactsAdapter.getProductByBarcode("737628064502"))
            .satisfies(ex -> {
                assertThat(ex.reason()).isEqualTo(ReasonEnum.CAPACITY);
                assertThat(ex.getCause()).isNull();
            });

        verifyNoMoreInteractions(openFoodFactsLookup);
    }
}
