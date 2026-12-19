package com.meterian.factory.file;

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
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.attribute.UserPrincipal;
import java.util.HashSet;
import java.util.Set;

/**
 * The Windows accounts that the private folder rule knows. Windows gives other names to the built-in accounts in
 * each language, so this class finds them from their SID with the Windows API. Only the Windows path uses this
 * class, because it calls the Windows API with the FFM API.
 */
final class WindowsAccounts {

    private static final String SYSTEM_SID = "S-1-5-18";
    private static final String ADMINISTRATORS_SID = "S-1-5-32-544";
    private static final String CREATOR_OWNER_SID = "S-1-3-0";
    private static final String TRUSTED_INSTALLER_SID =
            "S-1-5-80-956008885-3418522649-1831038044-1853292631-2271478464";
    private static final int NAME_CAPACITY = 256;
    private static final int TOKEN_QUERY = 0x0008;
    private static final int TOKEN_USER_CLASS = 1;
    private static final long TOKEN_USER_CAPACITY = 512;
    private static final int FAILURE = 0;
    private static final String LAST_ERROR = "GetLastError";

    private static final Linker LINKER = Linker.nativeLinker();
    private static final StructLayout CALL_STATE = Linker.Option.captureStateLayout();
    private static final VarHandle CALL_STATE_LAST_ERROR = CALL_STATE.varHandle(
            MemoryLayout.PathElement.groupElement(LAST_ERROR));

    private static UserPrincipal currentUser;
    private static Set<UserPrincipal> administrativeAccounts;
    private static Set<UserPrincipal> systemOwners;
    private static UserPrincipal creatorOwner;

    private WindowsAccounts() {
    }

    /**
     * The user of the process token. The default owner of a new file can be the group Administrators in an
     * elevated process, so this class reads the user from the token.
     */
    static synchronized UserPrincipal currentUser() throws IOException {
        if (currentUser == null) {
            currentUser = FileSystems.getDefault().getUserPrincipalLookupService()
                    .lookupPrincipalByName(lookupNameOfTokenUser());
        }
        return currentUser;
    }

    /** SYSTEM and the group Administrators. They can always take a file, as root can on Linux. */
    static synchronized Set<UserPrincipal> administrativeAccounts() throws IOException {
        if (administrativeAccounts == null) {
            administrativeAccounts = Set.of(lookupBySid(SYSTEM_SID), lookupBySid(ADMINISTRATORS_SID));
        }
        return administrativeAccounts;
    }

    /** The account in an entry for the children of a folder that Windows replaces by the creator of each child. */
    static synchronized UserPrincipal creatorOwner() throws IOException {
        if (creatorOwner == null) {
            creatorOwner = lookupBySid(CREATOR_OWNER_SID);
        }
        return creatorOwner;
    }

    /** The accounts that own the folders of Windows, for example {@code C:\} and {@code C:\Users}. */
    static synchronized Set<UserPrincipal> systemOwners() throws IOException {
        if (systemOwners == null) {
            Set<UserPrincipal> owners = new HashSet<>(administrativeAccounts());
            owners.add(lookupBySid(TRUSTED_INSTALLER_SID));
            systemOwners = Set.copyOf(owners);
        }
        return systemOwners;
    }

    /** Finds the name of the account with the Windows API, then the account of the JDK with that name. */
    static UserPrincipal lookupBySid(String sid) throws IOException {
        return FileSystems.getDefault().getUserPrincipalLookupService().lookupPrincipalByName(lookupNameOfSid(sid));
    }

    private static String lookupNameOfSid(String sid) throws IOException {
        NativeFunctions functions = NativeFunctions.load();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment callState = arena.allocate(CALL_STATE);
            MemorySegment sidPointer = arena.allocate(ValueLayout.ADDRESS);
            int converted = (int) invoke(functions.convertStringSidToSid(), callState,
                    arena.allocateFrom(sid, StandardCharsets.UTF_16LE), sidPointer);
            verifySuccess(converted, "ConvertStringSidToSidW", callState);
            MemorySegment binarySid = sidPointer.get(ValueLayout.ADDRESS, 0);
            try {
                return lookupAccountName(functions, arena, callState, binarySid);
            } finally {
                invoke(functions.localFree(), callState, binarySid);
            }
        }
    }

    /** TOKEN_USER starts with the address of the SID of the user. */
    private static String lookupNameOfTokenUser() throws IOException {
        NativeFunctions functions = NativeFunctions.load();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment callState = arena.allocate(CALL_STATE);
            MemorySegment process = (MemorySegment) invoke(functions.getCurrentProcess(), callState);
            MemorySegment tokenPointer = arena.allocate(ValueLayout.ADDRESS);
            int opened = (int) invoke(functions.openProcessToken(), callState, process, TOKEN_QUERY, tokenPointer);
            verifySuccess(opened, "OpenProcessToken", callState);
            MemorySegment token = tokenPointer.get(ValueLayout.ADDRESS, 0);
            try {
                MemorySegment tokenUser = arena.allocate(TOKEN_USER_CAPACITY, ValueLayout.ADDRESS.byteAlignment());
                MemorySegment returnedLength = arena.allocate(ValueLayout.JAVA_INT);
                int read = (int) invoke(functions.getTokenInformation(), callState, token, TOKEN_USER_CLASS,
                        tokenUser, (int) TOKEN_USER_CAPACITY, returnedLength);
                verifySuccess(read, "GetTokenInformation", callState);
                return lookupAccountName(functions, arena, callState, tokenUser.get(ValueLayout.ADDRESS, 0));
            } finally {
                invoke(functions.closeHandle(), callState, token);
            }
        }
    }

    private static String lookupAccountName(NativeFunctions functions, Arena arena, MemorySegment callState,
                                            MemorySegment binarySid) throws IOException {
        MemorySegment name = arena.allocate(ValueLayout.JAVA_CHAR, NAME_CAPACITY);
        MemorySegment nameLength = arena.allocateFrom(ValueLayout.JAVA_INT, NAME_CAPACITY);
        MemorySegment domain = arena.allocate(ValueLayout.JAVA_CHAR, NAME_CAPACITY);
        MemorySegment domainLength = arena.allocateFrom(ValueLayout.JAVA_INT, NAME_CAPACITY);
        MemorySegment accountType = arena.allocate(ValueLayout.JAVA_INT);
        int found = (int) invoke(functions.lookupAccountSid(), callState, MemorySegment.NULL, binarySid, name,
                nameLength, domain, domainLength, accountType);
        verifySuccess(found, "LookupAccountSidW", callState);
        String domainName = domain.getString(0, StandardCharsets.UTF_16LE);
        String accountName = name.getString(0, StandardCharsets.UTF_16LE);
        return domainName.isEmpty() ? accountName : domainName + "\\" + accountName;
    }

    private static void verifySuccess(int result, String functionName, MemorySegment callState) throws IOException {
        if (result == FAILURE) {
            int errorCode = (int) CALL_STATE_LAST_ERROR.get(callState, 0L);
            throw new IOException("The Windows function " + functionName + " failed with the error " + errorCode
                    + ".");
        }
    }

    /** A function of the Windows API throws no exception, so only a fault of the JVM can cause one here. */
    private static Object invoke(MethodHandle function, Object... arguments) {
        try {
            return function.invokeWithArguments(arguments);
        } catch (RuntimeException | Error exception) {
            throw exception;
        } catch (Throwable throwable) {
            throw new IllegalStateException("The call of a Windows function failed.", throwable);
        }
    }

    /** The functions load at the first call, because Linux and macOS have no advapi32. */
    private record NativeFunctions(MethodHandle convertStringSidToSid, MethodHandle lookupAccountSid,
                                   MethodHandle localFree, MethodHandle getCurrentProcess,
                                   MethodHandle openProcessToken, MethodHandle getTokenInformation,
                                   MethodHandle closeHandle) {

        private static NativeFunctions loaded;

        static synchronized NativeFunctions load() {
            if (loaded == null) {
                SymbolLookup advapi32 = SymbolLookup.libraryLookup("advapi32", Arena.global());
                SymbolLookup kernel32 = SymbolLookup.libraryLookup("kernel32", Arena.global());
                loaded = new NativeFunctions(
                        findFunction(advapi32, "ConvertStringSidToSidW",
                                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS)),
                        findFunction(advapi32, "LookupAccountSidW",
                                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                        ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                        ValueLayout.ADDRESS, ValueLayout.ADDRESS)),
                        findFunction(kernel32, "LocalFree",
                                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS)),
                        findFunction(kernel32, "GetCurrentProcess", FunctionDescriptor.of(ValueLayout.ADDRESS)),
                        findFunction(advapi32, "OpenProcessToken",
                                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
                                        ValueLayout.ADDRESS)),
                        findFunction(advapi32, "GetTokenInformation",
                                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
                                        ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS)),
                        findFunction(kernel32, "CloseHandle",
                                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS)));
            }
            return loaded;
        }

        /** Each function saves the error code of Windows in the call state, before a later call can change it. */
        private static MethodHandle findFunction(SymbolLookup library, String name, FunctionDescriptor descriptor) {
            return LINKER.downcallHandle(library.findOrThrow(name), descriptor,
                    Linker.Option.captureCallState(LAST_ERROR));
        }
    }
}
