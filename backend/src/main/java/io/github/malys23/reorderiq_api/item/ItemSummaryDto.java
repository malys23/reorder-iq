package io.github.malys23.reorderiq_api.item;

import io.github.malys23.reorderiq_api.reorder.StockStatus;

import java.math.BigDecimal;

public record ItemSummaryDto(Integer itemId, String name, String category, String supplierName, int onHand, int onOrder, double reorderPoint, StockStatus status) {
}