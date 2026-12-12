package com.expressai.web.asset;

import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class CatalogProductDtos {
  private CatalogProductDtos() {}

  public record CreateCatalogProductRequest(@NotBlank String name, String description, @Min(0) long amountMinor,
      String currency, Boolean available, @Min(0) Integer inventory, @Size(max = 24) String category,
      @NotBlank String imageUrl) {}

  public record UpdateCatalogProductRequest(String name, String description, @Min(0) Long amountMinor, String currency,
      Boolean available, @Min(0) Integer inventory, @Size(max = 24) String category, String imageUrl) {}

  public record CatalogProductResponse(String retailerId, String name, String description, long amountMinor,
      String currency, boolean available, Integer inventory, String category, String imageUrl) {
    public static CatalogProductResponse from(CatalogProduct p) {
      return new CatalogProductResponse(p.retailerId(), p.name(), p.description(), p.amountMinor(), p.currency(),
          p.available(), p.inventory(), p.category(), p.imageUrl());
    }
  }

  public record ImageUploadResponse(String url) {}
}
