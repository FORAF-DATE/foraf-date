package org.foraf.srvc.domain.port.in;

import org.foraf.srvc.domain.model.OphthalmicService;

public interface ServiceCommandUseCase {

    OphthalmicService create(CreateServiceCommand command);

    OphthalmicService update(UpdateServiceCommand command);

    OphthalmicService changeStatus(ChangeServiceStatusCommand command);
}
