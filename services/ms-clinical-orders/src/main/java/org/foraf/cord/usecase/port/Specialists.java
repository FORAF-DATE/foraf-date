package org.foraf.cord.usecase.port;

import java.util.UUID;

public interface Specialists {

    /** The specialist profile of the ophthalmologist signed in with this token. */
    UUID own(String bearerToken);
}
