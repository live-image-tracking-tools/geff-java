/*-
 * #%L
 * geff-java
 * %%
 * Copyright (C) 2025 - 2026 Ko Sugawara
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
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
