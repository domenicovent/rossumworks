package com.meterian.factory.process;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;

/**
 * A Job Object of Windows with the limit "kill on job close". Windows ends all the processes of the job when the
 * job ends. It also ends them when the last handle to the job closes, for example when the worker stops. A child
 * of a process in the job is also in the job. Only the Windows path uses this class, because it calls the Windows
 * API with the FFM API.
 */
final class WindowsJobObject implements AutoCloseable {

    private static final int JOB_OBJECT_EXTENDED_LIMIT_INFORMATION = 9;
    private static final int JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE = 0x2000;
    private static final int PROCESS_TERMINATE = 0x0001;
    private static final int PROCESS_SET_QUOTA = 0x0100;
    private static final int DO_NOT_INHERIT_HANDLE = 0;
    private static final int FAILURE = 0;
    private static final int EXIT_CODE_OF_A_TERMINATION = 1;
    private static final String LAST_ERROR = "GetLastError";

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup KERNEL32 = SymbolLookup.libraryLookup("kernel32", Arena.global());
    private static final StructLayout CALL_STATE = Linker.Option.captureStateLayout();
    private static final VarHandle CALL_STATE_LAST_ERROR = CALL_STATE.varHandle(
            MemoryLayout.PathElement.groupElement(LAST_ERROR));

    private static final MethodHandle CREATE_JOB_OBJECT = findFunction("CreateJobObjectW",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MethodHandle SET_INFORMATION_JOB_OBJECT = findFunction("SetInformationJobObject",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    private static final MethodHandle OPEN_PROCESS = findFunction("OpenProcess",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_INT));
    private static final MethodHandle ASSIGN_PROCESS_TO_JOB_OBJECT = findFunction("AssignProcessToJobObject",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MethodHandle TERMINATE_JOB_OBJECT = findFunction("TerminateJobObject",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    private static final MethodHandle CLOSE_HANDLE = findFunction("CloseHandle",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

    /**
     * JOBOBJECT_EXTENDED_LIMIT_INFORMATION on x64. The structure starts with JOBOBJECT_BASIC_LIMIT_INFORMATION.
     * The job uses only its field LimitFlags.
     */
    private static final StructLayout EXTENDED_LIMIT_INFORMATION = MemoryLayout.structLayout(
            ValueLayout.JAVA_LONG.withName("PerProcessUserTimeLimit"),
            ValueLayout.JAVA_LONG.withName("PerJobUserTimeLimit"),
            ValueLayout.JAVA_INT.withName("LimitFlags"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.JAVA_LONG.withName("MinimumWorkingSetSize"),
            ValueLayout.JAVA_LONG.withName("MaximumWorkingSetSize"),
            ValueLayout.JAVA_INT.withName("ActiveProcessLimit"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.JAVA_LONG.withName("Affinity"),
            ValueLayout.JAVA_INT.withName("PriorityClass"),
            ValueLayout.JAVA_INT.withName("SchedulingClass"),
            MemoryLayout.sequenceLayout(6, ValueLayout.JAVA_LONG).withName("IoInfo"),
            ValueLayout.JAVA_LONG.withName("ProcessMemoryLimit"),
            ValueLayout.JAVA_LONG.withName("JobMemoryLimit"),
            ValueLayout.JAVA_LONG.withName("PeakProcessMemoryUsed"),
            ValueLayout.JAVA_LONG.withName("PeakJobMemoryUsed"));
    private static final VarHandle LIMIT_FLAGS = EXTENDED_LIMIT_INFORMATION.varHandle(
            MemoryLayout.PathElement.groupElement("LimitFlags"));

    private final MemorySegment jobHandle;

    private WindowsJobObject(MemorySegment jobHandle) {
        this.jobHandle = jobHandle;
    }

    /** A new job without processes. When Windows refuses the limit, the job closes again. */
    static WindowsJobObject create() throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment callState = arena.allocate(CALL_STATE);
            MemorySegment jobHandle = (MemorySegment) invoke(CREATE_JOB_OBJECT, callState,
                    MemorySegment.NULL, MemorySegment.NULL);
            if (jobHandle.equals(MemorySegment.NULL)) {
                throw createFailure("CreateJobObjectW", callState);
            }
            WindowsJobObject job = new WindowsJobObject(jobHandle);
            try {
                job.setKillOnJobClose(arena, callState);
            } catch (IOException exception) {
                job.close();
                throw exception;
            }
            return job;
        }
    }

    /** Adds the process to the job. The children that the process starts after this call are also in the job. */
    void assign(long processId) throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment callState = arena.allocate(CALL_STATE);
            MemorySegment processHandle = (MemorySegment) invoke(OPEN_PROCESS, callState,
                    PROCESS_SET_QUOTA | PROCESS_TERMINATE, DO_NOT_INHERIT_HANDLE, (int) processId);
            if (processHandle.equals(MemorySegment.NULL)) {
                throw createFailure("OpenProcess", callState);
            }
            try {
                int result = (int) invoke(ASSIGN_PROCESS_TO_JOB_OBJECT, callState, jobHandle, processHandle);
                verifySuccess(result, "AssignProcessToJobObject", callState);
            } finally {
                closeHandle(processHandle);
            }
        }
    }

    /** Ends all the processes of the job at once. */
    void terminate() throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment callState = arena.allocate(CALL_STATE);
            int result = (int) invoke(TERMINATE_JOB_OBJECT, callState, jobHandle, EXIT_CODE_OF_A_TERMINATION);
            verifySuccess(result, "TerminateJobObject", callState);
        }
    }

    /** Because of the limit "kill on job close", the close also ends the processes that are still in the job. */
    @Override
    public void close() {
        closeHandle(jobHandle);
    }

    private void setKillOnJobClose(Arena arena, MemorySegment callState) throws IOException {
        MemorySegment information = arena.allocate(EXTENDED_LIMIT_INFORMATION);
        LIMIT_FLAGS.set(information, 0L, JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE);
        int result = (int) invoke(SET_INFORMATION_JOB_OBJECT, callState, jobHandle,
                JOB_OBJECT_EXTENDED_LIMIT_INFORMATION, information, (int) EXTENDED_LIMIT_INFORMATION.byteSize());
        verifySuccess(result, "SetInformationJobObject", callState);
    }

    /** A handle that does not close is not a reason to stop the work, so closeHandle ignores the result. */
    private static void closeHandle(MemorySegment handle) {
        try (Arena arena = Arena.ofConfined()) {
            invoke(CLOSE_HANDLE, arena.allocate(CALL_STATE), handle);
        }
    }

    private static void verifySuccess(int result, String functionName, MemorySegment callState) throws IOException {
        if (result == FAILURE) {
            throw createFailure(functionName, callState);
        }
    }

    private static IOException createFailure(String functionName, MemorySegment callState) {
        int errorCode = (int) CALL_STATE_LAST_ERROR.get(callState, 0L);
        return new IOException("The Windows function " + functionName + " failed with the error " + errorCode + ".");
    }

    /** A function of the Windows API throws no exception, so only a fault of the JVM can come out of the call. */
    private static Object invoke(MethodHandle function, Object... arguments) {
        try {
            return function.invokeWithArguments(arguments);
        } catch (RuntimeException | Error exception) {
            throw exception;
        } catch (Throwable throwable) {
            throw new IllegalStateException("The call of a Windows function failed.", throwable);
        }
    }

    /** Each function saves the error code of Windows in the call state, before a later call can change it. */
    private static MethodHandle findFunction(String name, FunctionDescriptor descriptor) {
        MemorySegment address = KERNEL32.findOrThrow(name);
        return LINKER.downcallHandle(address, descriptor, Linker.Option.captureCallState(LAST_ERROR));
    }
}
