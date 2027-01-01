package org.foraf.mrec.model;

import java.util.List;

/** What the ophthalmologist writes while the record is a draft. */
public record ClinicalContent(String reason, String diagnosis, String instructions, String privateObservations,
                              List<PrescriptionItem> prescription) {
}
