package org.foraf.cord.domain;

public enum OrderType {
    EXAM(true), REFERRAL(false);

    private final boolean needsExamCode;

    OrderType(boolean needsExamCode) {
        this.needsExamCode = needsExamCode;
    }

    /** Each type states its own rules, so a new one does not change the others. */
    public ExamCode examCode(ExamCode chosen) {
        if (needsExamCode && chosen == null) {
            throw new InvalidOrderException("An exam order needs the exam type");
        }
        return needsExamCode ? chosen : null;
    }
}
