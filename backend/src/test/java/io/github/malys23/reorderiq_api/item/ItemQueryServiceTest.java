package io.github.malys23.reorderiq_api.item;

import io.github.malys23.reorderiq_api.domain.DemandHistory;
import io.github.malys23.reorderiq_api.domain.Item;
import io.github.malys23.reorderiq_api.domain.StockLevel;
import io.github.malys23.reorderiq_api.domain.Supplier;
import io.github.malys23.reorderiq_api.reorder.ReorderResult;
import io.github.malys23.reorderiq_api.reorder.StockStatus;
import io.github.malys23.reorderiq_api.repository.DemandHistoryRepository;
import io.github.malys23.reorderiq_api.repository.ItemRepository;
import io.github.malys23.reorderiq_api.repository.StockLevelRepository;
import io.github.malys23.reorderiq_api.repository.SupplierRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
@Transactional
public class ItemQueryServiceTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Autowired ItemQueryService itemQueryService;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ItemRepository itemRepository;
    @Autowired StockLevelRepository stockLevelRepository;
    @Autowired DemandHistoryRepository demandHistoryRepository;

    private static final LocalDate START = LocalDate.of(2024, 11, 4);
    private Supplier supplier;

    private void saveItemAndStock(int id, int onHand, int onOrder, BigDecimal cost){
        itemRepository.save(new Item(
                id, "Test item " + id, "fasteners", supplier, cost, 9, "A"));
        stockLevelRepository.save(new StockLevel(id ,onHand, onOrder));
    }

    private void saveFlatDemand(int itemId, int weeks, int quantity){
        for(int i=0; i<weeks; i++){
            demandHistoryRepository.save(new DemandHistory(
                    itemId, START.plusWeeks(i), quantity, false));
        }
    }

    private Map<Integer, StockStatus> statusesById(List<ItemView> result){
        Map<Integer, StockStatus> statuses = new HashMap<>();
        for(ItemView itemView : result){
            statuses.put(itemView.item().getItemId(), itemView.stockStatus());
        }
        return statuses;
    }

    private Map<Integer, ReorderResult> resultsById(List<ItemView> result){
        Map<Integer, ReorderResult> reorderResults = new HashMap<>();
        for(ItemView itemView : result){
            reorderResults.put(itemView.item().getItemId(), itemView.reorderResult());
        }
        return reorderResults;
    }

    @BeforeEach
    void setUp(){
        supplier = supplierRepository.save(new Supplier(
                1, "Test Supplier", "fasteners",
                new BigDecimal("0.15"), new BigDecimal("0.90")));

        saveItemAndStock(1, 0, 50, new BigDecimal("0.35"));
        saveItemAndStock(2, 40, 20, new BigDecimal("0.35"));
        saveItemAndStock(3, 100, 0, new BigDecimal("0.35"));
        saveItemAndStock(4, 1000, 100, new BigDecimal("2.00"));

        for(Item item: itemRepository.findAll()){
            saveFlatDemand(item.getItemId(), 4, 70);
        }

        supplierRepository.flush();
        itemRepository.flush();
        stockLevelRepository.flush();
        demandHistoryRepository.flush();
    }

    @Test
    void checkNoFiltersGetsFourResults(){
        Pageable pageable = PageRequest.of(0, 10);
        Page<ItemSummaryDto> page = itemQueryService.list(null, null, pageable);

        assertThat(page.getContent()).hasSize(4);
        assertThat(page.getContent()).extracting(ItemSummaryDto::itemId).containsExactly(1,2,3,4);
    }

    @Test
    void checkStatusExcessReturnsOnlyItemFour(){
        Pageable pageable = PageRequest.of(0, 10);
        Page<ItemSummaryDto> page = itemQueryService.list(null, StockStatus.EXCESS, pageable);

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent()).extracting(ItemSummaryDto::itemId).containsExactly(4);
    }

    @Test
    void checkCapitalizationHasNoEffect(){
        Pageable pageable = PageRequest.of(0, 10);
        Page<ItemSummaryDto> lower = itemQueryService.list("item 2", null, pageable);
        Page<ItemSummaryDto> upper = itemQueryService.list("ITEm 2", null, pageable);

        assertThat(lower.getContent()).hasSize(1);
        assertThat(upper.getContent()).hasSize(1);
        assertThat(lower.getContent()).extracting(ItemSummaryDto::itemId).containsExactly(2);
        assertThat(lower.getContent()).isEqualTo(upper.getContent());
    }

    @Test
    void checkBothFiltersActive(){
        Pageable pageable = PageRequest.of(0, 10);
        Page<ItemSummaryDto> page = itemQueryService.list("item", StockStatus.OK, pageable);

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent()).extracting(ItemSummaryDto::itemId).containsExactly(3);
    }

    @Test
    void checkPagingFirstPage(){
        Pageable pageable = PageRequest.of(0, 2);
        Page<ItemSummaryDto> page = itemQueryService.list(null, null, pageable);

        assertThat(page.getTotalElements()).isEqualTo(4);
        assertThat(page.getContent()).extracting(ItemSummaryDto::itemId).containsExactly(1,2);
        assertThat(page.getTotalPages()).isEqualTo(2);
    }

    @Test
    void checkPagingSecondPage(){
        Pageable pageable = PageRequest.of(1, 2);
        Page<ItemSummaryDto> page = itemQueryService.list(null, null, pageable);

        assertThat(page.getTotalElements()).isEqualTo(4);
        assertThat(page.getContent()).extracting(ItemSummaryDto::itemId).containsExactly(3,4);
        assertThat(page.getTotalPages()).isEqualTo(2);
    }

    @Test
    void checkBeyondEndReturnsEmptyList(){
        Pageable pageable = PageRequest.of(5, 2);
        Page<ItemSummaryDto> page = itemQueryService.list(null, null, pageable);

        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isEqualTo(4);
        assertThat(page.getTotalPages()).isEqualTo(2);
    }

}
