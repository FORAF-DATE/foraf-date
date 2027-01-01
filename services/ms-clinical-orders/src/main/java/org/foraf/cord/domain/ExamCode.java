package org.foraf.cord.domain;

public enum ExamCode {
    VISUAL_FIELD("Visual field test"),
    MACULA_OCT("Macular OCT"),
    OPTIC_NERVE_OCT("Optic nerve OCT"),
    CORNEAL_TOPOGRAPHY("Corneal topography"),
    FUNDUS_PHOTOGRAPHY("Fundus photography"),
    OCULAR_ULTRASOUND("Ocular ultrasound"),
    OTHER("Other exam");

    private final String label;

    ExamCode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
