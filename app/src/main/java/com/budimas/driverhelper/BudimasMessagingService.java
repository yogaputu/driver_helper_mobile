package com.budimas.driverhelper;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
public final class BudimasMessagingService extends FirebaseMessagingService {
    @Override public void onNewToken(String token) { PushRegistration.newToken(this); }
    @Override public void onMessageReceived(RemoteMessage message) { PushRegistration.received(this,message.getData()); }
}
