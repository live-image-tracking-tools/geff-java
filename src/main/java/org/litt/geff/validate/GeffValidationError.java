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
