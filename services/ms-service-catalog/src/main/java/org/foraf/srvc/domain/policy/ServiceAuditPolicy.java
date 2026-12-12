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
     * Any change to the details is audited as {@code UPDATED} and an identical update produces none. The price is
     * not a service detail (it is one standard price for every service), so it is audited apart.
     */
    public static List<AuditAction> actionsForUpdate(OphthalmicService previous, OphthalmicService updated) {
        List<AuditAction> actions = new ArrayList<>(1);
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
        return actions;
    }

    public static AuditAction actionForStatus(boolean active) {
        return active ? AuditAction.ACTIVATED : AuditAction.DEACTIVATED;
    }
}
