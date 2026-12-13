package com.budimas.driverhelper;
public final class PushBindingPolicy {
    private PushBindingPolicy() {}
    public static boolean allowed(boolean enabled,String currentOwner,String registeredOwner,String revision,String incomingRevision,String installation,String incomingInstallation) {
        return enabled && currentOwner!=null && !currentOwner.isEmpty() && currentOwner.equals(registeredOwner)
            && revision!=null && !revision.isEmpty() && revision.equals(incomingRevision)
            && installation!=null && installation.equals(incomingInstallation);
    }
}
