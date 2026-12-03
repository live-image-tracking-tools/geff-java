package org.litt.geff.validate;

/**
 * Thrown by {@link GeffValidationReport#throwIfInvalid()} when a
 * {@link GeffValidator} run found at least one violation. Carries the whole
 * {@link GeffValidationReport}, so callers can inspect every error rather
 * than only the first one.
 * <p>
 * This is an unchecked exception: a validation failure is a malformed graph,
 * not an I/O problem, and callers should not have to declare it.
 *
 * @author Jean-Yves Tinevez
 */
public class GeffValidationException extends RuntimeException
{

	private static final long serialVersionUID = 1L;

	private final transient GeffValidationReport report;

	public GeffValidationException( final GeffValidationReport report )
	{
		super( report.toString() );
		this.report = report;
	}

	/** Returns the full report of violations that triggered this exception. */
	public GeffValidationReport report()
	{
		return report;
	}
}
