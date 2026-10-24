package com.budimas.driverhelper;

import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class FleetApiResponseTest {
    @Test public void nullLikeTokensCannotBecomeLoggedInSessions() {
        for (String token : new String[]{null,""," ","null","NULL"," undefined "}) assertFalse(AppSession.validToken(token));
        assertTrue(AppSession.validToken("fixture-bearer-value"));
    }

    @Test public void stale401CannotEraseNewerLogin() {
        assertTrue(AppSession.shouldExpireToken("old-session","old-session"));
        assertFalse(AppSession.shouldExpireToken("new-session","old-session"));
        assertFalse(AppSession.shouldExpireToken("new-session",null));
        assertFalse(AppSession.shouldExpireToken("null","null"));
    }

    private FleetApiClient.ApiException failure(int status, String payload, boolean authenticated) {
        try {
            FleetApiClient.parseResponse(status, payload, authenticated);
            fail("Expected a typed HTTP error");
            return null;
        } catch (FleetApiClient.ApiException error) {
            assertEquals(status, error.status);
            return error;
        }
    }

    @Test public void unauthorizedPlaintextHtmlJsonAndEmptyAllRequireLogin() {
        for (String payload : new String[]{"Unauthorized Access", "<html>Unauthorized</html>", "", "{\"message\":\"Expired\"}", "{broken"}) {
            FleetApiClient.ApiException error = failure(401, payload, true);
            assertTrue(FleetApiClient.isUnauthorized(error));
            assertFalse(FleetApiClient.isRetryable(error));
            assertTrue(error.getMessage().contains("masuk ulang"));
            assertTrue(error.getMessage().contains("data offline tetap tersimpan"));
            assertFalse(error.getMessage().contains("JSONObject"));
        }
    }

    @Test public void wrongLoginPasswordIsNotCalledAnExpiredSession() {
        String message = failure(401, "Unauthorized", false).getMessage();
        assertTrue(message.contains("password"));
        assertFalse(message.contains("offline"));
    }

    @Test public void forbiddenPreservesPermissionErrorWithoutLoggingOut() {
        FleetApiClient.ApiException error = failure(403, "{\"message\":\"Bukan penugasan akun ini\"}", true);
        assertFalse(FleetApiClient.isUnauthorized(error));
        assertFalse(FleetApiClient.isRetryable(error));
        assertEquals("Bukan penugasan akun ini", error.getMessage());
    }

    @Test public void plainProxyErrorDoesNotLeakInternalBodyAndCanRetry() {
        FleetApiClient.ApiException error = failure(502, "<html>internal-password-marker</html>", true);
        assertTrue(FleetApiClient.isRetryable(error));
        assertFalse(error.getMessage().contains("internal-password-marker"));
    }

    @Test public void invalidSuccessfulResponseCannotTriggerBlindPostRetry() {
        FleetApiClient.ApiException error = failure(200, "<html>proxy login</html>", true);
        assertFalse(FleetApiClient.isUnauthorized(error));
        assertFalse(FleetApiClient.isRetryable(error));
        assertTrue(error.getMessage().contains("sebelum mengulangi input"));
    }

    @Test public void normalJsonAndEmptySuccessRemainSupported() throws Exception {
        JSONObject response = FleetApiClient.parseResponse(200, "{\"status\":\"OK\",\"data\":{\"id\":39}}", true);
        assertEquals(39, response.getJSONObject("data").getInt("id"));
        assertEquals(0, FleetApiClient.parseResponse(204, "", true).length());
    }

    @Test public void businessErrorsRemainActionableWithoutRepeatingInput() {
        assertEquals("Stok tidak cukup", failure(409, "{\"message\":\"Stok tidak cukup\"}", true).getMessage());
        assertEquals("Input ditolak", failure(200, "{\"success\":false,\"message\":\"Input ditolak\"}", true).getMessage());
    }

    @Test public void rateLimitAndConnectivityMayRetryButAuthCannot() {
        assertTrue(FleetApiClient.isRetryable(failure(429, "", true)));
        assertTrue(FleetApiClient.isRetryable(new java.io.IOException("offline")));
        assertFalse(FleetApiClient.isUnauthorized(new java.io.IOException("offline")));
    }
}
