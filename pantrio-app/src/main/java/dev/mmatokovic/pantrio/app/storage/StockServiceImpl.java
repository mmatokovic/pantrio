package dev.mmatokovic.pantrio.app.storage;

import dev.mmatokovic.pantrio.domain.instance.Instance;
import dev.mmatokovic.pantrio.domain.instance.InstanceRepository;
import dev.mmatokovic.pantrio.domain.item.ItemRepository;
import dev.mmatokovic.pantrio.domain.storage.Storage;
import dev.mmatokovic.pantrio.domain.storage.StorageItemRequest;
import dev.mmatokovic.pantrio.domain.storage.StorageItemResponse;
import dev.mmatokovic.pantrio.domain.storage.StorageItemUpdateRequest;
import dev.mmatokovic.pantrio.domain.storage.StorageRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StockServiceImpl implements StockService {

    private final StorageRepository storageRepository;
    private final StorageMapper storageMapper;
    private final InstanceRepository instanceRepository;
    private final ItemRepository itemRepository;
    private final Clock clock;

    @Override
    @Transactional
    public StorageItemResponse addInstance(Long storageId, StorageItemRequest request) {
        var storage = findStorage(storageId);
        var item = itemRepository.findById(request.itemId())
            .orElseThrow(() -> new EntityNotFoundException("Item " + request.itemId() + " not found"));
        var instance = Instance.create(storage, item, request.quantity(), request.expiryDate(), LocalDateTime.now(clock));
        return storageMapper.toItemResponse(instanceRepository.save(instance));
    }

    @Override
    @Transactional
    public StorageItemResponse updateInstance(Long storageId, Long itemId, StorageItemUpdateRequest request) {
        var instance = findInstance(storageId, itemId);
        instance.restock(request.quantity(), request.expiryDate(), LocalDateTime.now(clock));
        return storageMapper.toItemResponse(instanceRepository.save(instance));
    }

    @Override
    @Transactional(readOnly = true)
    public List<StorageItemResponse> listStock(Long storageId) {
        if (!storageRepository.existsById(storageId)) {
            throw new EntityNotFoundException("Storage " + storageId + " not found");
        }
        return storageMapper.toItemResponseList(instanceRepository.findAllByStorageId(storageId));
    }

    @Override
    @Transactional(readOnly = true)
    public StorageItemResponse getItem(Long storageId, Long itemId) {
        return storageMapper.toItemResponse(findInstance(storageId, itemId));
    }

    @Override
    @Transactional
    public void deleteInstance(Long storageId, Long itemId) {
        instanceRepository.delete(findInstance(storageId, itemId));
    }

    private Storage findStorage(Long id) {
        return storageRepository.findById(id)
            .orElseThrow(() -> new EntityNotFoundException("Storage " + id + " not found"));
    }

    private Instance findInstance(Long storageId, Long itemId) {
        return instanceRepository.findByStorageIdAndItemId(storageId, itemId)
            .orElseThrow(() -> new EntityNotFoundException("Item " + itemId + " not found in storage " + storageId));
    }
}
