package org.foraf.pay.application.port;

/** Keeps a scheduled job to one instance at a time. */
public interface JobLock {

    /** Runs the work unless another instance is running the same job. */
    void runAlone(String job, Runnable work);
}
