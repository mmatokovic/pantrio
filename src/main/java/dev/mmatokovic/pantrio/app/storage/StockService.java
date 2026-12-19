package dev.mmatokovic.pantrio.app.storage;

import dev.mmatokovic.pantrio.domain.storage.StorageItemRequest;
import dev.mmatokovic.pantrio.domain.storage.StorageItemResponse;
import dev.mmatokovic.pantrio.domain.storage.StorageItemUpdateRequest;

import java.util.List;

public interface StockService {

    StorageItemResponse addInstance(Long storageId, StorageItemRequest request);

    StorageItemResponse updateInstance(Long storageId, Long itemId, StorageItemUpdateRequest request);

    List<StorageItemResponse> listStock(Long storageId);

    StorageItemResponse getItem(Long storageId, Long itemId);

    void deleteInstance(Long storageId, Long itemId);
}
