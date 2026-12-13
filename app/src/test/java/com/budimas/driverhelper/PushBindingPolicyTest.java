package com.budimas.driverhelper;
import org.junit.Test;
import static org.junit.Assert.*;
public class PushBindingPolicyTest {
 @Test public void onlyCurrentAuthenticatedBindingDisplays() {
  assertTrue(PushBindingPolicy.allowed(true,"owner","owner","2","2","device","device"));
  assertFalse(PushBindingPolicy.allowed(false,"owner","owner","2","2","device","device"));
  assertFalse(PushBindingPolicy.allowed(true,"other","owner","2","2","device","device"));
  assertFalse(PushBindingPolicy.allowed(true,"","","2","2","device","device"));
  assertFalse(PushBindingPolicy.allowed(true,"owner","owner","2","1","device","device"));
  assertFalse(PushBindingPolicy.allowed(true,"owner","owner","","","device","device"));
  assertFalse(PushBindingPolicy.allowed(true,"owner","owner","2","2","device","other"));
 }
}
