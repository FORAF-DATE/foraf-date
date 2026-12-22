package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.foraf.medp.application.port.SpecialtyDirectory;
import org.foraf.medp.application.usecase.SpecialtyQueryHandler;
import org.foraf.medp.domain.ServiceCatalogUnavailableException;
import org.foraf.medp.domain.Specialty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SpecialtyQueryHandlerUnitTest {

    private SpecialtyDirectory directory;
    private SpecialtyQueryHandler handler;

    @BeforeEach
    void setUp() {
        directory = mock(SpecialtyDirectory.class);
        handler = new SpecialtyQueryHandler(directory);
    }

    @Test
    void asksTheCatalogWithTheCallersTokenAndReturnsWhatItKnows() {
        Specialty retina = new Specialty(UUID.randomUUID(), "Retina", true);
        Set<UUID> ids = Set.of(retina.id());
        when(directory.findByIds(ids, "token")).thenReturn(CompletableFuture.completedFuture(List.of(retina)));

        assertEquals(List.of(retina), handler.find(ids, "token"));
    }

    @Test
    void doesNotAskTheCatalogWithoutIds() {
        assertEquals(List.of(), handler.find(Set.of(), "token"));

        verifyNoInteractions(directory);
    }

    @Test
    void anUnavailableCatalogIsReportedAsSuch() {
        Set<UUID> ids = Set.of(UUID.randomUUID());
        when(directory.findByIds(any(), any())).thenReturn(CompletableFuture.failedFuture(
                new ServiceCatalogUnavailableException("MS-ServiceCatalog is unavailable", null)));

        assertThrows(ServiceCatalogUnavailableException.class, () -> handler.find(ids, "token"));
        verify(directory).findByIds(ids, "token");
    }
}
