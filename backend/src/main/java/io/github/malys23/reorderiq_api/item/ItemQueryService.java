package io.github.malys23.reorderiq_api.item;

import io.github.malys23.reorderiq_api.reorder.StockStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Transactional(readOnly = true)
@Service
public class ItemQueryService {
    private final ItemStatusService itemStatusService;

    public ItemQueryService(ItemStatusService itemStatusService){
        this.itemStatusService = itemStatusService;
    }

    private ItemSummaryDto toSummary(ItemView view){
        return new ItemSummaryDto(view.item().getItemId(), view.item().getName(), view.item().getCategory(), view.item().getSupplier().getName(),
                view.stockLevel().getOnHand(), view.stockLevel().getOnOrder(), view.reorderResult().reorderPoint(), view.stockStatus());
    }

    //item summary
    public Page<ItemSummaryDto> list(String search, StockStatus status, Pageable pageable){
        List<ItemView> views = itemStatusService.loadAll();
        //filter
        List<ItemView> filtered = new ArrayList<>();
        for(ItemView view : views){
            boolean matchesSearch = search==null || search.isBlank() || view.item().getName().toLowerCase().contains(search.toLowerCase().trim());
            boolean matchesStatus = status==null || view.stockStatus().equals(status);
            if (matchesSearch && matchesStatus){
                filtered.add(view);
            }
        }

        //Sort
        filtered.sort(Comparator.comparing(view -> view.item().getName(), String.CASE_INSENSITIVE_ORDER));

        //Cut page
        long start = pageable.getOffset();
        long end = Math.min(start + pageable.getPageSize(), filtered.size());
        List<ItemView> pageItems;
        if (start >= filtered.size()){pageItems = List.of(); }
        else{pageItems = filtered.subList((int)start, (int)end); }

        //Map DTOs
        List<ItemSummaryDto> dtoList = new ArrayList<>();
        for (ItemView view : pageItems){
            dtoList.add(toSummary(view));
        }

        //return
        return new PageImpl<>(dtoList, pageable, filtered.size());
    }

}
