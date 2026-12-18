package com.meterian.factory.process;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * On Windows, each process that ProcessGroupLauncher starts gets its own Job Object, and a stop ends the job: the
 * process and all its descendants end at once, with no grace time. A short gap exists between the start of the
 * process and its addition to the job. As a second safety step, the stop also ends the descendants that
 * ProcessHandle finds.
 */
final class WindowsProcessTree {

    private static final System.Logger LOGGER = System.getLogger(WindowsProcessTree.class.getName());
    private static final Duration EXIT_TIMEOUT = Duration.ofSeconds(2);
    private static final Map<Process, WindowsJobObject> JOBS = new ConcurrentHashMap<>();

    private WindowsProcessTree() {
    }

    /**
     * The job exists before the start, so the gap is only the addition of the process to the job. Without a job,
     * the stop still ends the descendants that ProcessHandle finds, so a failure of the job is not fatal.
     */
    static Process start(ProcessBuilder builder) throws IOException {
        Optional<WindowsJobObject> job = createJob();
        Process process;
        try {
            process = builder.start();
        } catch (IOException exception) {
            job.ifPresent(WindowsJobObject::close);
            throw exception;
        }
        job.ifPresent(createdJob -> addToJob(process, createdJob));
        return process;
    }

    private static Optional<WindowsJobObject> createJob() {
        try {
            return Optional.of(WindowsJobObject.create());
        } catch (IOException exception) {
            LOGGER.log(System.Logger.Level.WARNING, "The Job Object cannot be created: {0}",
                    exception.getMessage());
            return Optional.empty();
        }
    }

    private static void addToJob(Process process, WindowsJobObject job) {
        try {
            job.assign(process.pid());
            JOBS.put(process, job);
        } catch (IOException exception) {
            job.close();
            LOGGER.log(System.Logger.Level.WARNING, "The process {0} is not in a Job Object: {1}",
                    process.pid(), exception.getMessage());
        }
    }

    /** The descendants are read before the end of the job, because after it ProcessHandle finds none. */
    static void terminate(Process process) {
        List<ProcessHandle> descendants = process.descendants().toList();
        WindowsJobObject job = JOBS.remove(process);
        if (job != null) {
            endJob(job);
        }
        descendants.forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        waitForExit(process);
    }

    private static void endJob(WindowsJobObject job) {
        try (job) {
            job.terminate();
        } catch (IOException exception) {
            LOGGER.log(System.Logger.Level.WARNING, "The Job Object did not end: {0}", exception.getMessage());
        }
    }

    private static void waitForExit(Process process) {
        try {
            process.waitFor(EXIT_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
