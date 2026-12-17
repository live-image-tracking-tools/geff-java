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
package org.litt.geff.props;

import org.janelia.saalfeldlab.n5.zarr.DType;

import net.imglib2.Dimensions;
import net.imglib2.util.Intervals;

/**
 * Describes a property type.
 *
 * @param identifier
 *            the identifier of the property
 * @param elementType
 *            whether the
 * @param isVarLength
 * @param isOptional
 * @param dType
 * @param dimensions
 */
public record GeffPropertySpec(
		String identifier,
		ElementType elementType,
		boolean isVarLength,
		boolean isOptional,
		DType dType,
		Dimensions dimensions )
{

	@Override
	public String toString()
	{
		return "GeffPropertySpec[" +
				"identifier='" + identifier + '\'' +
				", elementType=" + elementType +
				", isVarLength=" + isVarLength +
				", isOptional=" + isOptional +
				", dType=" + dType +
				", numDimensions=" + numDimensions() +
				", dimensions=" + ( dimensions == null ? "null" : "{" + Intervals.toString( dimensions ) + "}" ) +
				']';
	}

	public int numDimensions()
	{
		return dimensions.numDimensions();
	}
}
