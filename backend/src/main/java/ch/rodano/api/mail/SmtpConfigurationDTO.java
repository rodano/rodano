package ch.rodano.api.mail;

public record SmtpConfigurationDTO(
	String host,
	int port,
	String username,
	boolean authenticationEnabled,
	boolean startTlsEnabled,
	String senderEmail
) {
}
