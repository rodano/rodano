package ch.rodano.core.services.cron;

import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ch.rodano.configuration.model.cron.Cron;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CronRunnerServiceImplTest {
	private static final ZonedDateTime LAST_RUN = ZonedDateTime.parse("2026-01-01T10:00:00Z");

	@Test
	@DisplayName("A cron that has never been run is due")
	public void cronNeverRunIsDue() {
		assertTrue(CronRunnerServiceImpl.isDue(cron(1, ChronoUnit.HOURS), null, LAST_RUN));
	}

	@Test
	@DisplayName("A cron is not due before its interval has elapsed")
	public void cronIsNotDueBeforeInterval() {
		final var cron = cron(1, ChronoUnit.HOURS);
		assertFalse(CronRunnerServiceImpl.isDue(cron, LAST_RUN, LAST_RUN.plusMinutes(1)));
		assertFalse(CronRunnerServiceImpl.isDue(cron, LAST_RUN, LAST_RUN.plusMinutes(59)));
	}

	@Test
	@DisplayName("A cron is due once its interval has elapsed")
	public void cronIsDueAfterInterval() {
		final var cron = cron(1, ChronoUnit.HOURS);
		assertTrue(CronRunnerServiceImpl.isDue(cron, LAST_RUN, LAST_RUN.plusHours(1)));
		assertTrue(CronRunnerServiceImpl.isDue(cron, LAST_RUN, LAST_RUN.plusDays(2)));
	}

	@Test
	@DisplayName("A cron without interval is never due")
	public void cronWithoutIntervalIsNeverDue() {
		assertFalse(CronRunnerServiceImpl.isDue(cron(null, ChronoUnit.HOURS), null, LAST_RUN));
		assertFalse(CronRunnerServiceImpl.isDue(cron(1, null), null, LAST_RUN));
	}

	private static Cron cron(final Integer interval, final ChronoUnit intervalUnit) {
		final var cron = new Cron();
		cron.setId("CRON");
		cron.setInterval(interval);
		cron.setIntervalUnit(intervalUnit);
		return cron;
	}
}
