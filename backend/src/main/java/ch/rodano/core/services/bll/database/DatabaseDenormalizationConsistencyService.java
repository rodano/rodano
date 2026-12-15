package ch.rodano.core.services.bll.database;

import java.util.List;

public interface DatabaseDenormalizationConsistencyService {

	/**
	 * Detect inconsistent denormalized values and optionally apply corrections.
	 * @param dryRun whether to report corrections without persisting them
	 * @return the detected inconsistencies grouped by consistency check
	 */
	List<DenormalizationInconsistencyGroup> fixInconsistencies(boolean dryRun);

}
