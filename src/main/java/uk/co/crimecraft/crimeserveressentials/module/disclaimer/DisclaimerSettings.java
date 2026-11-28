package uk.co.crimecraft.crimeserveressentials.module.disclaimer;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import java.nio.file.Path;
import java.net.URI;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;

public record DisclaimerSettings(int revision, String title, String text, String url) {
    public static final String DEFAULT_TEXT = """
            Calemi & Kray's Organized Crime — Player Disclaimer

            Welcome. We aim to provide an enjoyable community where players treat one another with respect. Read this disclaimer and the server rules before joining.

            FICTIONAL THEMES
            This server contains fictional crime, drug-related game mechanics, violence, strong language, and non-graphic sexual references or depictions. These themes are part of the game and do not endorse or encourage real-world criminal activity, drug use, or harmful behaviour.

            REAL-WORLD CONDUCT
            Do not promote real-world drug use, advertise or arrange drug sales, or provide instructions for obtaining or using illegal substances. Fictional in-game mechanics do not make these activities acceptable in our community.

            SEXUAL CONTENT AND RESPECT
            Non-graphic references and depictions may appear in the game. Pornography, depictions of explicit sexual activity, sexual harassment, unsolicited sexual messages, and any sexualisation of minors are prohibited. Treat others respectfully. Discrimination, threats, bullying, and harassment are not acceptable.

            AGE AND PARENTAL CONSENT
            To continue, you must confirm that you are 18 or older, or that a parent or guardian has reviewed this disclaimer and given you permission to play. Parental consent does not remove the server rules or permit prohibited content. If you cannot make this confirmation, leave the server.

            RAISING CONCERNS
            Contact the staff team through the server's established channels if you encounter prohibited content or behaviour. Include relevant details where possible. Staff will review concerns and take appropriate action.

            AI-GENERATED CONTENT
            We use AI-generated images and other AI-assisted content in this project. This is a deliberate creative choice. Unsolicited opinions, complaints, or debates about our use of AI are not welcome. Keep feedback focused on specific content or gameplay issues; you may still report content that breaks the server rules through the usual staff channels.

            CONTRIBUTIONS AND REFUNDS
            Financial contributions are voluntary and help fund hosting, maintenance, and development. Contributing does not give you immunity from moderation, ownership of the server, or a guarantee of permanent access or continued operation.
            Contributions are normally non-refundable, including following a moderation action, except where a refund is required by applicable law or payment-provider requirements. Subject to applicable law, refund requests trigger automatic punishment, and initiating a chargeback results in a server ban. Nothing in this policy excludes statutory rights that cannot legally be excluded or authorises punishment for exercising protected rights.

            MODERATION
            Breaching the rules may result in warnings, mutes, removal of content, kicks, or temporary or permanent bans, depending on the circumstances. Contributors and other players are subject to the same rules. Contact staff if you believe a moderation decision was made in error.

            YOUR ACKNOWLEDGEMENT
            By continuing, you confirm that you have read and acknowledge this disclaimer, agree to follow the server rules, and meet the age or parental-consent requirement above. If you decline, you will be disconnected. Changes to this disclaimer may require a new acknowledgement.
            """.strip();
    public DisclaimerSettings {
        if (revision < 1 || title == null || title.isBlank() || title.length() > 128 || text == null || text.length() > 8192 || url == null || url.length() > 2048)
            throw new IllegalArgumentException("Invalid disclaimer: positive revision, title 1–128, text 1–8192 and URL up to 2048 characters required.");
        if (!url.isEmpty()) {
            var uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null)
                throw new IllegalArgumentException("Disclaimer URL must be an HTTPS address without credentials.");
        }
    }
    public void requireContent(){if(text.isBlank())throw new IllegalArgumentException("Populate [disclaimer] text with the full disclaimer before enabling the disclaimer module.");}
    /** Rendering accepts LF, not visible carriage-return glyphs. Keep stored text/fingerprints untouched. */
    public static String displayText(String text) { return text.replace("\r\n", "\n").replace('\r', '\n'); }
    public static DisclaimerSettings configured() {
        return new DisclaimerSettings(EssentialsConfig.DISCLAIMER_REVISION.get(), EssentialsConfig.DISCLAIMER_TITLE.get(), EssentialsConfig.DISCLAIMER_TEXT.get(), EssentialsConfig.DISCLAIMER_URL.get());
    }
    public static DisclaimerSettings read(Path path) {
        try (var file = CommentedFileConfig.of(path)) {
            file.load();
            // Existing configuration files gain these defaults on their next startup.
            Object revision=file.get("disclaimer.revision"), title=file.get("disclaimer.title"), text=file.get("disclaimer.text"), url=file.get("disclaimer.url");
            if (!(revision instanceof Integer r) || !(title instanceof String t) || !(text instanceof String body) || !(url instanceof String link))
                throw new IllegalArgumentException("[disclaimer] requires revision, title, text and url.");
            return new DisclaimerSettings(r,t,body,link);
        }
    }
    public String fingerprint() {
        return com.google.common.hash.Hashing.sha256().hashString(revision+"\u0000"+title+"\u0000"+text+"\u0000"+url,java.nio.charset.StandardCharsets.UTF_8).toString();
    }
}
