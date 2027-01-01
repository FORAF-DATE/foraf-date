package org.foraf.mrec.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PrescriptionItem(@NotBlank @Size(max = 160) String medication, @NotBlank @Size(max = 80) String dose,
                               @NotBlank @Size(max = 80) String frequency, @NotNull @Size(max = 80) String duration) {
}
