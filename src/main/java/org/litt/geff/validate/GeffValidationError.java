package org.litt.geff.validate;

/**
 * A single violation found by {@link GeffValidator}. An error names the check
 * that failed, a human-readable message, and — when the violation concerns a
 * specific element of the graph — the index of that element. Errors for
 * metadata-level problems carry an element index of {@code -1}.
 *
 * @author Jean-Yves Tinevez
 */
public final class GeffValidationError
{

	/** The check that failed, e.g. {@code "sphere"} or {@code "structure"}. */
	private final String check;

	/** Human-readable description of the violation. */
	private final String message;

	/**
	 * Index of the offending element, or {@code -1} when the violation is not
	 * tied to a specific element.
	 */
	private final long elementIndex;

	public GeffValidationError( final String check, final String message, final long elementIndex )
	{
		this.check = check;
		this.message = message;
		this.elementIndex = elementIndex;
	}

	public String check()
	{
		return check;
	}

	public String message()
	{
		return message;
	}

	/**
	 * Returns the index of the offending element, or {@code -1} when the
	 * violation is not tied to a specific element.
	 */
	public long elementIndex()
	{
		return elementIndex;
	}

	@Override
	public String toString()
	{
		if ( elementIndex < 0 )
			return String.format( "[%s] %s", check, message );
		return String.format( "[%s] %s (element %d)", check, message, elementIndex );
	}
}
