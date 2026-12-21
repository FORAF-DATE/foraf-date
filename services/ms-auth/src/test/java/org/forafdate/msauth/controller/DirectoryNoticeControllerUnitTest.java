package org.forafdate.msauth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.forafdate.msauth.dto.DirectoryNotice;
import org.forafdate.msauth.dto.DirectoryNotice.Event;
import org.forafdate.msauth.service.DirectoryNoticeService;
import org.junit.jupiter.api.Test;

class DirectoryNoticeControllerUnitTest {

    @Test
    void doesNotExistWhenNoSecretIsConfigured() {
        DirectoryNoticeService service = mock(DirectoryNoticeService.class);
        DirectoryNoticeController controller = new DirectoryNoticeController(service, "");

        var response = controller.receive("anything", new DirectoryNotice(Event.ACCOUNT_DISABLED, "ana", null, null));

        assertEquals(404, response.getStatusCode().value());
        verifyNoInteractions(service);
    }
}
