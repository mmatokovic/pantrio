package dev.mmatokovic.pantrio.app.storage;

import dev.mmatokovic.pantrio.domain.exception.ConflictException;
import dev.mmatokovic.pantrio.domain.storage.Storage;
import dev.mmatokovic.pantrio.domain.storage.StorageRepository;
import dev.mmatokovic.pantrio.domain.storage.StorageRequest;
import dev.mmatokovic.pantrio.domain.storage.StorageResponse;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StorageServiceImpl implements StorageService {

    private final StorageRepository storageRepository;
    private final StorageMapper storageMapper;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public List<StorageResponse> listStorages(Pageable pageable) {
        return storageMapper.toResponseList(storageRepository.findAllBy(pageable).getContent());
    }

    @Override
    @Transactional(readOnly = true)
    public StorageResponse getStorage(Long id) {
        return storageMapper.toResponse(findStorage(id));
    }

    @Override
    @Transactional
    public StorageResponse createStorage(StorageRequest request) {
        if (storageRepository.existsByName(request.name())) {
            throw new ConflictException("Storage with name " + request.name() + " already exists");
        }
        return storageMapper.toResponse(storageRepository.save(Storage.create(request.name(), request.description(), request.disabled(), LocalDateTime.now(clock))));
    }

    @Override
    @Transactional
    public StorageResponse updateStorage(Long id, StorageRequest request) {
        var storage = findStorage(id);
        storage.update(request.name(), request.description(), request.disabled(), LocalDateTime.now(clock));
        return storageMapper.toResponse(storageRepository.save(storage));
    }

    @Override
    @Transactional
    public void deleteStorage(Long id) {
        storageRepository.delete(findStorage(id));
    }

    private Storage findStorage(Long id) {
        return storageRepository.findById(id)
            .orElseThrow(() -> new EntityNotFoundException("Storage " + id + " not found"));
    }
}
