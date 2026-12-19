package dev.mmatokovic.pantrio.app.storage;

import dev.mmatokovic.pantrio.app.item.ItemMapperImpl;
import dev.mmatokovic.pantrio.domain.exception.ConflictException;
import dev.mmatokovic.pantrio.domain.storage.Storage;
import dev.mmatokovic.pantrio.domain.storage.StorageRepository;
import dev.mmatokovic.pantrio.domain.storage.StorageRequest;
import dev.mmatokovic.pantrio.domain.storage.StorageResponse;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StorageServiceImplShould {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 28, 12, 0);
    private static final Clock CLOCK = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

    @Mock
    private StorageRepository storageRepository;

    @Test
    void listStorages_returnMappedPage() {
        var storageService = new StorageServiceImpl(storageRepository, new StorageMapperImpl(new ItemMapperImpl()), CLOCK);
        when(storageRepository.findAllBy(PageRequest.of(0, 10))).thenReturn(new SliceImpl<>(List.of(Storage.create("Fridge", null, false, NOW))));

        var response = storageService.listStorages(PageRequest.of(0, 10));

        assertThat(response).isEqualTo(List.of(new StorageResponse(null, "Fridge", null, false, NOW, NOW)));
        verifyNoMoreInteractions(storageRepository);
    }

    @Test
    void getStorage_returnMappedStorage() {
        var storageService = new StorageServiceImpl(storageRepository, new StorageMapperImpl(new ItemMapperImpl()), CLOCK);
        when(storageRepository.findById(1L)).thenReturn(Optional.of(Storage.create("Fridge", "Kitchen", true, NOW)));

        var response = storageService.getStorage(1L);

        assertThat(response).isEqualTo(new StorageResponse(null, "Fridge", "Kitchen", true, NOW, NOW));
        verifyNoMoreInteractions(storageRepository);
    }

    @Test
    void getStorage_throwEntityNotFound_whenStorageDoesNotExist() {
        var storageService = new StorageServiceImpl(storageRepository, new StorageMapperImpl(new ItemMapperImpl()), CLOCK);
        when(storageRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatExceptionOfType(EntityNotFoundException.class)
            .isThrownBy(() -> storageService.getStorage(1L))
            .withMessage("Storage 1 not found");
        verifyNoMoreInteractions(storageRepository);
    }

    @Test
    void createStorage_saveNewStorageFromRequest() {
        var storageService = new StorageServiceImpl(storageRepository, new StorageMapperImpl(new ItemMapperImpl()), CLOCK);
        when(storageRepository.existsByName("Fridge")).thenReturn(false);
        // A new entity has no identity to stub with, so the repository echoes what it is given
        when(storageRepository.save(any(Storage.class))).then(returnsFirstArg());

        var response = storageService.createStorage(new StorageRequest("Fridge", "Kitchen fridge", null));

        assertThat(response).isEqualTo(new StorageResponse(null, "Fridge", "Kitchen fridge", false, NOW, NOW));
        verifyNoMoreInteractions(storageRepository);
    }

    @Test
    void createStorage_throwConflict_whenNameIsTaken() {
        var storageService = new StorageServiceImpl(storageRepository, new StorageMapperImpl(new ItemMapperImpl()), CLOCK);
        var request = new StorageRequest("Fridge", null, false);
        when(storageRepository.existsByName("Fridge")).thenReturn(true);

        assertThatExceptionOfType(ConflictException.class)
            .isThrownBy(() -> storageService.createStorage(request))
            .withMessage("Storage with name Fridge already exists");
        verifyNoMoreInteractions(storageRepository);
    }

    @Test
    void updateStorage_applyRequestToExistingStorage() {
        var storageService = new StorageServiceImpl(storageRepository, new StorageMapperImpl(new ItemMapperImpl()), CLOCK);
        var storage = Storage.create("Fridge", null, false, NOW);
        when(storageRepository.findById(1L)).thenReturn(Optional.of(storage));
        when(storageRepository.save(storage)).thenReturn(storage);

        var response = storageService.updateStorage(1L, new StorageRequest("Pantry", "Dry goods", true));

        assertThat(response).isEqualTo(new StorageResponse(null, "Pantry", "Dry goods", true, NOW, NOW));
        verifyNoMoreInteractions(storageRepository);
    }

    @Test
    void updateStorage_enableStorage_whenDisabledIsMissing() {
        var storageService = new StorageServiceImpl(storageRepository, new StorageMapperImpl(new ItemMapperImpl()), CLOCK);
        var storage = Storage.create("Fridge", null, true, NOW);
        when(storageRepository.findById(1L)).thenReturn(Optional.of(storage));
        when(storageRepository.save(storage)).thenReturn(storage);

        var response = storageService.updateStorage(1L, new StorageRequest("Pantry", null, null));

        assertThat(response).isEqualTo(new StorageResponse(null, "Pantry", null, false, NOW, NOW));
        verifyNoMoreInteractions(storageRepository);
    }

    @Test
    void updateStorage_throwEntityNotFound_whenStorageDoesNotExist() {
        var storageService = new StorageServiceImpl(storageRepository, new StorageMapperImpl(new ItemMapperImpl()), CLOCK);
        var request = new StorageRequest("Pantry", null, false);
        when(storageRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatExceptionOfType(EntityNotFoundException.class)
            .isThrownBy(() -> storageService.updateStorage(99L, request))
            .withMessage("Storage 99 not found");
        verifyNoMoreInteractions(storageRepository);
    }

    @Test
    void deleteStorage_deleteExistingStorage() {
        var storageService = new StorageServiceImpl(storageRepository, new StorageMapperImpl(new ItemMapperImpl()), CLOCK);
        var storage = Storage.create("Fridge", null, false, NOW);
        when(storageRepository.findById(1L)).thenReturn(Optional.of(storage));

        storageService.deleteStorage(1L);

        verify(storageRepository).delete(storage);
        verifyNoMoreInteractions(storageRepository);
    }

    @Test
    void deleteStorage_throwEntityNotFound_whenStorageDoesNotExist() {
        var storageService = new StorageServiceImpl(storageRepository, new StorageMapperImpl(new ItemMapperImpl()), CLOCK);
        when(storageRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatExceptionOfType(EntityNotFoundException.class)
            .isThrownBy(() -> storageService.deleteStorage(99L))
            .withMessage("Storage 99 not found");
        verifyNoMoreInteractions(storageRepository);
    }
}
