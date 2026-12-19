package dev.mmatokovic.pantrio.infra.openfoodfacts;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

public record OpenFoodFactsProductResponse(
    @Nullable String code,
    @Nullable Product product,
    @Nullable Integer status,
    @JsonProperty("status_verbose")
    @Nullable String statusVerbose
) {
    public record Product(
        @Nullable String code,
        @JsonProperty("product_name")
        @Nullable String productName,
        @JsonProperty("product_quantity")
        @Nullable String quantity,
        @JsonProperty("product_quantity_unit")
        @Nullable String unit,
        @JsonProperty("image_url")
        @Nullable String imageUrl
   ) { }
}
