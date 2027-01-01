package org.foraf.cord.usecase.port;

import org.foraf.cord.domain.ClinicalOrder;

public interface OrderDocument {

    byte[] draw(ClinicalOrder order);
}
