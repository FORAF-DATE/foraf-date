package org.foraf.srvc.domain.policy;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.foraf.srvc.domain.model.AuditAction;
import org.foraf.srvc.domain.model.OphthalmicService;

/** Decides which audit actions a change to a service produces. */
public final class ServiceAuditPolicy {

    private ServiceAuditPolicy() {
    }

    /**
     * A price change is audited as {@code PRICE_CHANGED} and any other change to the details as
     * {@code UPDATED}; an update that changes both produces both entries, and an identical update none.
     */
    public static List<AuditAction> actionsForUpdate(OphthalmicService previous, OphthalmicService updated) {
        List<AuditAction> actions = new ArrayList<>(2);
        boolean otherDetailsChanged = !previous.specialtyId().equals(updated.specialtyId())
                || !previous.compatibleSpecialtyIds().equals(updated.compatibleSpecialtyIds())
                || !previous.code().equals(updated.code())
                || !previous.name().equals(updated.name())
                || !Objects.equals(previous.description(), updated.description())
                || previous.durationMinutes() != updated.durationMinutes()
                || previous.requiresPreparation() != updated.requiresPreparation();
        if (otherDetailsChanged) {
            actions.add(AuditAction.UPDATED);
        }
        if (previous.price().compareTo(updated.price()) != 0) {
            actions.add(AuditAction.PRICE_CHANGED);
        }
        return actions;
    }

    public static AuditAction actionForStatus(boolean active) {
        return active ? AuditAction.ACTIVATED : AuditAction.DEACTIVATED;
    }
}
