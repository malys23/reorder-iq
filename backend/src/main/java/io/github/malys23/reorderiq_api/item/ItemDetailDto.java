package io.github.malys23.reorderiq_api.item;

import io.github.malys23.reorderiq_api.reorder.StockStatus;

import java.math.BigDecimal;
import java.util.List;

public record ItemDetailDto(Integer itemId, String name, String category, String supplierName, int onHand, int onOrder,
                            double reorderPoint, StockStatus status, double safetStock, double dailyMean, double dailyStdDev,
                            int leadTimeDays, String abcClass, BigDecimal unitCost, int suggestedQuantity,
                            boolean insufficientHistory, List<DemandPointDto> recentDemand) {
}
