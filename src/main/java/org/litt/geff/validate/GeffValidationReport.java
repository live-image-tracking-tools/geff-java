package org.litt.geff.validate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The outcome of a {@link GeffValidator} run: every violation found by the
 * validation battery, collected rather than thrown one at a time. A report is
 * valid when its error list is empty.
 * <p>
 * The validator returns a report without throwing; callers that want the
 * exception behavior call {@link #throwIfInvalid()}, which throws a single
 * {@link GeffValidationException} carrying the whole report.
 *
 * @author Jean-Yves Tinevez
 */
public final class GeffValidationReport
{

	private final List< GeffValidationError > errors = new ArrayList<>();

	/** Adds a violation to this report. */
	void add( final GeffValidationError error )
	{
		errors.add( error );
	}

	/** Adds a violation not tied to a specific element. */
	void add( final String check, final String message )
	{
		add( new GeffValidationError( check, message, -1 ) );
	}

	/**
	 * Adds a violation tied to a specific element of the graph.
	 */
	void add( final String check, final String message, final long elementIndex )
	{
		add( new GeffValidationError( check, message, elementIndex ) );
	}

	/** Returns {@code true} if no violation was found. */
	public boolean isValid()
	{
		return errors.isEmpty();
	}

	/** Returns the violations found, in the order the checks ran. */
	public List< GeffValidationError > errors()
	{
		return Collections.unmodifiableList( errors );
	}

	/**
	 * Throws a {@link GeffValidationException} carrying this report if it
	 * holds at least one violation. Does nothing on a valid report.
	 *
	 * @throws GeffValidationException
	 *             if this report is not valid.
	 */
	public void throwIfInvalid() throws GeffValidationException
	{
		if ( !isValid() )
			throw new GeffValidationException( this );
	}

	@Override
	public String toString()
	{
		if ( isValid() )
			return "The graph is valid.";
		final StringBuilder sb = new StringBuilder( "The graph is invalid (" + errors.size() + " error"
				+ ( errors.size() == 1 ? "" : "s" ) + "):" );
		for ( final GeffValidationError error : errors )
			sb.append( "\n - " ).append( error );
		return sb.toString();
	}
}
