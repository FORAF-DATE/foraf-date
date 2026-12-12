package org.foraf.srvc.unit;

import static org.foraf.srvc.unit.TestData.CORNEA;
import static org.foraf.srvc.unit.TestData.GLAUCOMA;
import static org.foraf.srvc.unit.TestData.RETINA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.foraf.srvc.application.query.SpecialistCompatibilityQueryHandler;
import org.foraf.srvc.domain.exception.ServiceNotFoundException;
import org.foraf.srvc.domain.exception.SpecialistAccessDeniedException;
import org.foraf.srvc.domain.exception.SpecialistDirectoryUnavailableException;
import org.foraf.srvc.domain.exception.SpecialistNotFoundException;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.SpecialistSummary;
import org.foraf.srvc.domain.port.out.CompatibilityCache;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.foraf.srvc.domain.port.out.SpecialistDirectory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SpecialistCompatibilityQueryHandlerUnitTest {

    private ServiceRepository services;
    private SpecialistDirectory directory;
    private CompatibilityCache cache;
    private SpecialistCompatibilityQueryHandler handler;

    @BeforeEach
    void setUp() {
        services = mock(ServiceRepository.class);
        directory = mock(SpecialistDirectory.class);
        cache = mock(CompatibilityCache.class);
        when(cache.findSpecialistsForService(any())).thenReturn(Optional.empty());
        when(cache.findServiceIdsForSpecialist(any())).thenReturn(Optional.empty());
        handler = new SpecialistCompatibilityQueryHandler(services, directory, cache);
    }

    private OphthalmicService stored(UUID specialtyId, Set<UUID> compatible, boolean active) {
        OphthalmicService service = TestData.service(specialtyId, compatible, active);
        when(services.findById(service.id())).thenReturn(Optional.of(service));
        return service;
    }

    private void bySpecialty(UUID specialtyId, SpecialistSummary... specialists) {
        when(directory.findActiveBySpecialty(specialtyId, "token"))
                .thenReturn(CompletableFuture.completedFuture(List.of(specialists)));
    }

    @Test
    void anUnknownServiceIsNotFound() {
        UUID id = UUID.randomUUID();
        when(services.findById(id)).thenReturn(Optional.empty());

        assertThrows(ServiceNotFoundException.class, () -> handler.listSpecialistsForService(id, true, "token"));
        verifyNoInteractions(directory, cache);
    }

    @Test
    void anInactiveServiceIsHiddenFromCallersWhoCannotSeeInactiveOnes() {
        OphthalmicService inactive = stored(RETINA, Set.of(), false);

        assertThrows(ServiceNotFoundException.class,
                () -> handler.listSpecialistsForService(inactive.id(), false, "token"));
        verifyNoInteractions(directory);
    }

    @Test
    void aCachedListIsReturnedWithoutCallingTheDirectory() {
        OphthalmicService service = stored(RETINA, Set.of(), true);
        List<SpecialistSummary> cached = List.of(TestData.specialist("Ana", true, RETINA));
        when(cache.findSpecialistsForService(service.id())).thenReturn(Optional.of(cached));

        assertEquals(cached, handler.listSpecialistsForService(service.id(), false, "token"));
        verifyNoInteractions(directory);
        verify(cache, never()).saveSpecialistsForService(any(), anyList());
    }

    @Test
    void aMissMergesPrimaryAndCompatibleSpecialtiesWithoutDuplicatesSortedByName() {
        OphthalmicService service = stored(RETINA, Set.of(GLAUCOMA), true);
        SpecialistSummary both = TestData.specialist("Zoe", true, RETINA, GLAUCOMA);
        SpecialistSummary retina = TestData.specialist("ana", true, RETINA);
        SpecialistSummary glaucoma = TestData.specialist("Beto", true, GLAUCOMA);
        bySpecialty(RETINA, both, retina);
        bySpecialty(GLAUCOMA, glaucoma, both);

        List<SpecialistSummary> result = handler.listSpecialistsForService(service.id(), false, "token");

        assertEquals(List.of(retina, glaucoma, both), result);
        verify(cache).saveSpecialistsForService(service.id(), result);
    }

    @Test
    void inactiveSpecialistsReportedByTheDirectoryAreDropped() {
        OphthalmicService service = stored(RETINA, Set.of(), true);
        SpecialistSummary active = TestData.specialist("Ana", true, RETINA);
        bySpecialty(RETINA, active, TestData.specialist("Beto", false, RETINA));

        assertEquals(List.of(active), handler.listSpecialistsForService(service.id(), false, "token"));
    }

    @Test
    void aServiceWithNoSpecialistsYieldsAnEmptyListThatIsCached() {
        OphthalmicService service = stored(CORNEA, Set.of(), true);
        bySpecialty(CORNEA);

        assertTrue(handler.listSpecialistsForService(service.id(), false, "token").isEmpty());
        verify(cache).saveSpecialistsForService(service.id(), List.of());
    }

    @Test
    void anInactiveServiceSeenByAnAdminIsNotCached() {
        OphthalmicService inactive = stored(RETINA, Set.of(), false);
        bySpecialty(RETINA, TestData.specialist("Ana", true, RETINA));

        assertEquals(1, handler.listSpecialistsForService(inactive.id(), true, "token").size());
        verify(cache, never()).saveSpecialistsForService(any(), anyList());
    }

    @Test
    void anUnavailableDirectoryFailsTheReadAndCachesNothing() {
        OphthalmicService service = stored(RETINA, Set.of(GLAUCOMA), true);
        bySpecialty(RETINA, TestData.specialist("Ana", true, RETINA));
        when(directory.findActiveBySpecialty(GLAUCOMA, "token")).thenReturn(CompletableFuture.failedFuture(
                new SpecialistDirectoryUnavailableException("down", null)));

        assertThrows(SpecialistDirectoryUnavailableException.class,
                () -> handler.listSpecialistsForService(service.id(), false, "token"));
        verify(cache, never()).saveSpecialistsForService(any(), anyList());
    }

    @Test
    void aRejectedTokenIsReportedAsAccessDenied() {
        OphthalmicService service = stored(RETINA, Set.of(), true);
        when(directory.findActiveBySpecialty(RETINA, "token")).thenReturn(
                CompletableFuture.failedFuture(new SpecialistAccessDeniedException(403)));

        assertThrows(SpecialistAccessDeniedException.class,
                () -> handler.listSpecialistsForService(service.id(), false, "token"));
    }

    @Test
    void aSpecialistsServicesAreThoseMatchingItsSpecialtiesAndAreCached() {
        OphthalmicService retina = TestData.service(RETINA, Set.of(), true);
        OphthalmicService glaucomaCompatible = TestData.service(CORNEA, Set.of(GLAUCOMA), true);
        OphthalmicService cornea = TestData.service(CORNEA, Set.of(), true);
        when(services.findAll(false)).thenReturn(List.of(retina, glaucomaCompatible, cornea));
        SpecialistSummary specialist = TestData.specialist("Ana", true, RETINA, GLAUCOMA);
        when(directory.findSpecialist(specialist.id(), "token"))
                .thenReturn(CompletableFuture.completedFuture(Optional.of(specialist)));

        List<OphthalmicService> result = handler.listServicesForSpecialist(specialist.id(), "token");

        assertEquals(List.of(retina, glaucomaCompatible), result);
        verify(cache).saveServiceIdsForSpecialist(specialist.id(), List.of(retina.id(), glaucomaCompatible.id()));
    }

    @Test
    void aCachedListOfServiceIdsSkipsTheDirectory() {
        OphthalmicService one = TestData.service(RETINA, Set.of(), true);
        OphthalmicService two = TestData.service(CORNEA, Set.of(), true);
        when(services.findAll(false)).thenReturn(List.of(one, two));
        UUID specialistId = UUID.randomUUID();
        when(cache.findServiceIdsForSpecialist(specialistId)).thenReturn(Optional.of(List.of(two.id())));

        assertEquals(List.of(two), handler.listServicesForSpecialist(specialistId, "token"));
        verifyNoInteractions(directory);
    }

    @Test
    void anInactiveSpecialistHasNoServicesAndIsNotCached() {
        SpecialistSummary inactive = TestData.specialist("Ana", false, RETINA);
        when(directory.findSpecialist(inactive.id(), "token"))
                .thenReturn(CompletableFuture.completedFuture(Optional.of(inactive)));

        assertTrue(handler.listServicesForSpecialist(inactive.id(), "token").isEmpty());
        verify(cache, never()).saveServiceIdsForSpecialist(any(), anyList());
    }

    @Test
    void anUnknownSpecialistIsNotFound() {
        UUID id = UUID.randomUUID();
        when(directory.findSpecialist(id, "token")).thenReturn(CompletableFuture.completedFuture(Optional.empty()));

        assertThrows(SpecialistNotFoundException.class, () -> handler.listServicesForSpecialist(id, "token"));
    }

    @Test
    void anUnavailableDirectoryFailsTheServiceListAndCachesNothing() {
        UUID id = UUID.randomUUID();
        when(directory.findSpecialist(id, "token")).thenReturn(CompletableFuture.failedFuture(
                new SpecialistDirectoryUnavailableException("down", null)));

        assertThrows(SpecialistDirectoryUnavailableException.class, () -> handler.listServicesForSpecialist(id, "token"));
        verify(cache, never()).saveServiceIdsForSpecialist(any(), anyList());
    }
}
