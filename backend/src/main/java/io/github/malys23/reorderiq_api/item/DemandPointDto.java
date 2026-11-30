package io.github.malys23.reorderiq_api.item;

import java.time.LocalDate;

public record DemandPointDto(LocalDate weekStart, int quantity) {
}
