package uk.co.crimecraft.crimeserveressentials.module.disclaimer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class DisclaimerSettingsTest {
    @Test void windowsAndOldMacLineBreaksRenderAsParagraphsWithoutChangingStoredAcceptance() {
        String body="Player Disclaimer\r\n\r\nWelcome.\r\nFICTIONAL THEMES\rLast line.";
        var settings=new DisclaimerSettings(1,"Title",body,"");
        assertEquals("Player Disclaimer\n\nWelcome.\nFICTIONAL THEMES\nLast line.",DisclaimerSettings.displayText(settings.text()));
        assertEquals(body,settings.text());
        String original=com.google.common.hash.Hashing.sha256().hashString("1\u0000Title\u0000"+body+"\u0000",java.nio.charset.StandardCharsets.UTF_8).toString();
        assertEquals(original,settings.fingerprint());
    }
    @Test void payloadNormalizesOldServerTextAndKeepsBlankLinesAndAcknowledgementFields() {
        var token=java.util.UUID.randomUUID();
        var payload=new DisclaimerPayload(token,true,false,"Title","First\r\n\r\nSecond\rThird","https://example.com","Feedback");
        assertEquals("First\n\nSecond\nThird",payload.text());assertEquals(token,payload.token());
        assertTrue(payload.open());assertFalse(payload.accepted());assertEquals("Feedback",payload.feedback());
        assertEquals("Plain\n\ntext",DisclaimerSettings.displayText("Plain\n\ntext"));
        assertEquals(payload.text(),DisclaimerSettings.displayText(payload.text()));
    }
    @Test void validatesBoundedContentAndSecureOptionalLink(){
        assertThrows(IllegalArgumentException.class,()->new DisclaimerSettings(1,"Title","Body","http://example.com"));
        assertThrows(IllegalArgumentException.class,()->new DisclaimerSettings(1,"Title","Body","https://user:pass@example.com"));
        assertThrows(IllegalArgumentException.class,()->new DisclaimerSettings(0,"Title","Body",""));
        assertThrows(IllegalArgumentException.class,()->new DisclaimerSettings(1,"Title","x".repeat(8193),""));
        assertThrows(IllegalArgumentException.class,()->new DisclaimerSettings(1,"Title","","").requireContent());
        assertDoesNotThrow(()->new DisclaimerSettings(1,"Title",DisclaimerSettings.DEFAULT_TEXT,"").requireContent());
    }
    @Test void changingRevisionTitleTextOrLinkChangesAcceptanceFingerprint(){
        String original=new DisclaimerSettings(1,"Title","Body","").fingerprint();
        assertNotEquals(original,new DisclaimerSettings(2,"Title","Body","").fingerprint());
        assertNotEquals(original,new DisclaimerSettings(1,"Other","Body","").fingerprint());
        assertNotEquals(original,new DisclaimerSettings(1,"Title","Other","").fingerprint());
        assertNotEquals(original,new DisclaimerSettings(1,"Title","Body","https://example.com").fingerprint());
    }
}
