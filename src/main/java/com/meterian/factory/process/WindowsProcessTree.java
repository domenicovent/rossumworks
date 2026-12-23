package com.meterian.factory.process;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * On Windows, each process that ProcessGroupLauncher starts gets its own Job Object. The end of the job ends the
 * process and all its descendants at once, with no grace time. With a ProcessBuilder, a short gap exists between the
 * start of the process and its addition to the job. A suspended start has no gap. As a second safety step, terminate
 * also ends the descendants that ProcessHandle finds.
 */
final class WindowsProcessTree {

    private static final System.Logger LOGGER = System.getLogger(WindowsProcessTree.class.getName());
    private static final Map<Process, WindowsJobObject> JOBS = new ConcurrentHashMap<>();

    private WindowsProcessTree() {
    }

    /**
     * The job exists before the start, so the gap is only the addition of the process to the job. Without a job,
     * terminate still ends the descendants that ProcessHandle finds, so a failure of the job is not fatal.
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
        job.ifPresent(createdJob -> keepOrCloseJob(process, createdJob, assignToJob(process.pid(), createdJob)));
        return process;
    }

    /** The process joins the job while it is suspended, so here no gap exists. */
    static Process startSuspended(SuspendedProcessStarter starter) throws IOException {
        Optional<WindowsJobObject> job = createJob();
        AtomicBoolean assigned = new AtomicBoolean();
        Process process;
        try {
            process = starter.start(processId ->
                    job.ifPresent(createdJob -> assigned.set(assignToJob(processId, createdJob))));
        } catch (IOException | RuntimeException exception) {
            job.ifPresent(WindowsJobObject::close);
            throw exception;
        }
        job.ifPresent(createdJob -> keepOrCloseJob(process, createdJob, assigned.get()));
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

    private static boolean assignToJob(long processId, WindowsJobObject job) {
        try {
            job.assign(processId);
            return true;
        } catch (IOException exception) {
            LOGGER.log(System.Logger.Level.WARNING, "The process {0} is not in a Job Object: {1}",
                    processId, exception.getMessage());
            return false;
        }
    }

    /** terminate finds the job of the process here. A job without the process has no use. */
    private static void keepOrCloseJob(Process process, WindowsJobObject job, boolean assigned) {
        if (assigned) {
            JOBS.put(process, job);
        } else {
            job.close();
        }
    }

    /**
     * Reads the descendants before the end of the job, because after it ProcessHandle finds none. A process of
     * another library can have no handle of its own, so the handle comes from the process ID.
     */
    static void terminate(Process process) {
        List<ProcessHandle> descendants = ProcessHandle.of(process.pid())
                .map(handle -> handle.descendants().toList())
                .orElse(List.of());
        WindowsJobObject job = JOBS.remove(process);
        if (job != null) {
            endJob(job);
        }
        descendants.forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        ProcessGroup.waitForExit(process);
    }

    private static void endJob(WindowsJobObject job) {
        try (job) {
            job.terminate();
        } catch (IOException exception) {
            LOGGER.log(System.Logger.Level.WARNING, "The Job Object did not end: {0}", exception.getMessage());
        }
    }

}
