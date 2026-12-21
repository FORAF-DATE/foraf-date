package org.foraf.srvc.domain.port.in;

import org.foraf.srvc.domain.model.OphthalmicService;

public interface ServiceCommandUseCase {

    OphthalmicService changeStatus(ChangeServiceStatusCommand command);
}
