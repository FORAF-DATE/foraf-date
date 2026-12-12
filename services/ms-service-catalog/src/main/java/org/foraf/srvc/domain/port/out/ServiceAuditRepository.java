package org.foraf.srvc.domain.port.out;

import org.foraf.srvc.domain.model.ServiceAuditEntry;

public interface ServiceAuditRepository {

    void record(ServiceAuditEntry entry);
}
