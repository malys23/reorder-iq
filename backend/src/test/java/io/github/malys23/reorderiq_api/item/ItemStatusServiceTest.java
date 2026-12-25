package io.github.malys23.reorderiq_api.item;

import io.github.malys23.reorderiq_api.domain.DemandHistory;
import io.github.malys23.reorderiq_api.domain.Item;
import io.github.malys23.reorderiq_api.domain.StockLevel;
import io.github.malys23.reorderiq_api.domain.Supplier;
import io.github.malys23.reorderiq_api.exception.ItemNotFoundException;
import io.github.malys23.reorderiq_api.reorder.ReorderResult;
import io.github.malys23.reorderiq_api.reorder.ReorderService;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.AssertionsForClassTypes.within;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
@Transactional
public class ItemStatusServiceTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Autowired SupplierRepository supplierRepository;
    @Autowired ItemStatusService itemStatusService;
    @Autowired ItemRepository itemRepository;
    @Autowired StockLevelRepository stockLevelRepository;
    @Autowired DemandHistoryRepository demandHistoryRepository;
    @Autowired ReorderService reorderService;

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

    private void saveDemandRange(int itemId, int weekStart, int weekEnd, int quantity){
        for(int i=weekStart; i<=weekEnd; i++){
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
    void itemReturnsCorrectSizeAndStatus(){
        List<ItemView> result = itemStatusService.loadAll();
        Map<Integer, StockStatus> statuses = statusesById(result);

        assertThat(result).hasSize(4);
        assertThat(statuses.get(1)).isEqualTo(StockStatus.STOCKOUT);
        assertThat(statuses.get(2)).isEqualTo(StockStatus.BELOW_REORDER_POINT);
        assertThat(statuses.get(3)).isEqualTo(StockStatus.OK);
        assertThat(statuses.get(4)).isEqualTo(StockStatus.EXCESS);
    }

    @Test
    void reorderPointsAreNinety(){
        List<ItemView> result = itemStatusService.loadAll();
        Map<Integer, ReorderResult> reorderResults = resultsById(result);

        assertThat(reorderResults.get(1).reorderPoint()).isCloseTo(90, within(0.001));
        assertThat(reorderResults.get(2).reorderPoint()).isCloseTo(90, within(0.001));
        assertThat(reorderResults.get(3).reorderPoint()).isCloseTo(90, within(0.001));
        assertThat(reorderResults.get(4).reorderPoint()).isCloseTo(90, within(0.001));
    }

    @Test
    void loadAllAndPerItemAgree(){
        List<ItemView> result = itemStatusService.loadAll();
        Map<Integer, ReorderResult> reorderResults = resultsById(result);

        assertThat(reorderResults.get(1).reorderPoint()).isEqualTo(reorderService.calculateForItem(1).reorderPoint());
        assertThat(reorderResults.get(2).reorderPoint()).isEqualTo(reorderService.calculateForItem(2).reorderPoint());
        assertThat(reorderResults.get(3).reorderPoint()).isEqualTo(reorderService.calculateForItem(3).reorderPoint());
        assertThat(reorderResults.get(4).reorderPoint()).isEqualTo(reorderService.calculateForItem(4).reorderPoint());
    }

    @Test
    void noDemandNoOnHandCaseGivesInsufficientHistoryAndStockOut(){
        saveItemAndStock(5, 0, 50, new BigDecimal("0.35"));
        List<ItemView> result = itemStatusService.loadAll();

        Map<Integer, StockStatus> statuses = statusesById(result);
        Map<Integer, ReorderResult> reorderResults = resultsById(result);

        assertThat(statuses.get(5)).isEqualTo(StockStatus.STOCKOUT);
        assertThat(reorderResults.get(5).insufficientHistory()).isTrue();
    }

    @Test
    void loadAllNoDemandCaseGivesInsufficientHistoryAndExcess(){
        saveItemAndStock(6, 40, 50, new BigDecimal("0.35"));
        List<ItemView> result = itemStatusService.loadAll();

        Map<Integer, StockStatus> statuses = statusesById(result);
        Map<Integer, ReorderResult> reorderResults = resultsById(result);

        assertThat(statuses.get(6)).isEqualTo(StockStatus.EXCESS);
        assertThat(reorderResults.get(6).insufficientHistory()).isTrue();
    }

    @Test
    void loadAllMissingStockRowThrowsError(){
        itemRepository.save(new Item(
                7, "Test item " + 7, "fasteners", supplier, new BigDecimal("0.35"), 9, "A"));

        assertThatThrownBy(()-> itemStatusService.loadAll())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No stock level for item 7");
    }

    @Test
    void loadAllWindowApplied(){
        saveItemAndStock(8, 100, 0, new BigDecimal("0.35"));
        saveDemandRange(8, 0, 3, 1000);
        saveDemandRange(8, 4, 29, 70);
        for(int i=1; i<5; i++){
            saveDemandRange(i, 4, 29, 70);
        }
        itemRepository.flush();
        stockLevelRepository.flush();
        demandHistoryRepository.flush();
        List<ItemView> all = itemStatusService.loadAll();
        Map<Integer, ReorderResult> reorderResults = resultsById(all);

        assertThat(reorderResults.get(8).weeksUsed()).isEqualTo(26);
        assertThat(reorderResults.get(8).dailyMean()).isEqualTo(10);
        assertThat(reorderResults.get(8).dailyStdDev()).isEqualTo(0);
        assertThat(reorderResults.get(8).reorderPoint()).isEqualTo(90);
    }

    @Test
    void variableDemandThroughLoadAll(){
        saveItemAndStock(9, 100, 0,  new BigDecimal("0.35"));
        saveDemandRange(9, 0, 0, 60);
        saveDemandRange(9, 1, 1, 80);
        itemRepository.flush();
        stockLevelRepository.flush();
        demandHistoryRepository.flush();
        List<ItemView> all = itemStatusService.loadAll();
        Map<Integer, ReorderResult> reorderResults = resultsById(all);

        assertThat(reorderResults.get(9).weeksUsed()).isEqualTo(2);
        assertThat(reorderResults.get(9).dailyMean()).isCloseTo(10, within(0.01));
        assertThat(reorderResults.get(9).dailyStdDev()).isCloseTo(5.345, within(0.001));
        assertThat(reorderResults.get(9).safetyStock()).isCloseTo(32.87, within(0.01));
        assertThat(reorderResults.get(9).reorderPoint()).isCloseTo(122.87, within(0.01));
    }

    @Test
    void checkLoadOneAgreesLoadAll(){
        List<ItemView> all = itemStatusService.loadAll();
        Map<Integer, StockStatus> statuses = statusesById(all);
        Map<Integer, ReorderResult> reorderResults = resultsById(all);

        ItemView item1 = itemStatusService.loadOne(1);
        ItemView item4 = itemStatusService.loadOne(4);

        assertThat(item1.stockStatus()).isEqualTo(statuses.get(1));
        assertThat(item1.reorderResult().reorderPoint()).isEqualTo(reorderResults.get(1).reorderPoint());
        assertThat(item1.reorderResult().safetyStock()).isEqualTo(reorderResults.get(1).safetyStock());
        assertThat(item1.reorderResult().dailyMean()).isEqualTo(reorderResults.get(1).dailyMean());
        assertThat(item4.stockStatus()).isEqualTo(statuses.get(4));
        assertThat(item4.reorderResult().reorderPoint()).isEqualTo(reorderResults.get(4).reorderPoint());
        assertThat(item4.reorderResult().safetyStock()).isEqualTo(reorderResults.get(4).safetyStock());
        assertThat(item4.reorderResult().dailyMean()).isEqualTo(reorderResults.get(4).dailyMean());
    }

    @Test
    void loadOneWindowApplied(){
        saveItemAndStock(8, 100, 0, new BigDecimal("0.35"));
        saveDemandRange(8, 0, 3, 1000);
        saveDemandRange(8, 4, 29, 70);
        itemRepository.flush();
        stockLevelRepository.flush();
        demandHistoryRepository.flush();
        ItemView item8 = itemStatusService.loadOne(8);

        assertThat(item8.reorderResult().weeksUsed()).isEqualTo(26);
        assertThat(item8.reorderResult().dailyMean()).isEqualTo(10);
        assertThat(item8.reorderResult().dailyStdDev()).isEqualTo(0);
        assertThat(item8.reorderResult().reorderPoint()).isEqualTo(90);
    }

    @Test
    void variableDemandThroughLoadOne(){
        saveItemAndStock(9, 100, 0,  new BigDecimal("0.35"));
        saveDemandRange(9, 0, 0, 60);
        saveDemandRange(9, 1, 1, 80);
        itemRepository.flush();
        stockLevelRepository.flush();
        demandHistoryRepository.flush();
        ItemView item9 = itemStatusService.loadOne(9);

        assertThat(item9.reorderResult().weeksUsed()).isEqualTo(2);
        assertThat(item9.reorderResult().dailyMean()).isCloseTo(10, within(0.01));
        assertThat(item9.reorderResult().dailyStdDev()).isCloseTo(5.345, within(0.001));
        assertThat(item9.reorderResult().safetyStock()).isCloseTo(32.87, within(0.01));
        assertThat(item9.reorderResult().reorderPoint()).isCloseTo(122.87, within(0.01));
    }

    @Test
    void loadOneUnknownItemThrows(){
        assertThatThrownBy(()-> itemStatusService.loadOne(999999))
                .isInstanceOf(ItemNotFoundException.class);
    }

    @Test
    void loadOneMissingStockRowThrows(){
        itemRepository.save(new Item(9, "Test item 9", "fasteners", supplier, new BigDecimal("0.35"), 9, "A"));
        itemRepository.flush();

        assertThatThrownBy(()-> itemStatusService.loadOne(9))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No stock level for item 9");
    }

    @Test
    void loadOneNoDemandGivesInsufficientHistory(){
        saveItemAndStock(10, 100, 0, new BigDecimal("0.35"));
        itemRepository.flush();
        stockLevelRepository.flush();
        ItemView item10 = itemStatusService.loadOne(10);

        assertThat(item10.reorderResult().insufficientHistory()).isTrue();
        assertThat(item10.reorderResult().weeksUsed()).isEqualTo(0);
        assertThat(item10.reorderResult().reorderPoint()).isEqualTo(0);
        assertThat(item10.stockStatus()).isEqualTo(StockStatus.EXCESS);
    }
}