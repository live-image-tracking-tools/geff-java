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

import net.imglib2.Dimensions;

/**
 * Describes the runtime type of a {@code GeffProperty}:
 * <ul>
 * <li>the ImgLib2 type of the property values</li>
 * <li>whether the property is var-length (or fixed-length)</li>
 * <li>whether the property is optional (that is, may be undefined for some
 * elements)</li>
 * <li>the dimensions of the property (per element)</li>
 * </ul>
 * For var-length properties, the dimensions may vary per element. By
 * convention, the dimensions are specified as {@code [0,..., 0]} for var-length
 * properties. Only the number of dimensions is relevant (and is the same for
 * all elements).
 * <p>
 * The {@code GeffPropertyType} determines whether properties can be converted
 * into each other and which field constructor types they may bind to.
 *
 * @param type
 *            the Class of property values (e.g. {@code DoubleType.class},
 *            {@code GenericLongType.class}, {@code String.class})
 * @param isVarLength
 *            {@code true} if the property is var-length
 * @param isOptional
 *            {@code true} if the property is optional (that is, may be
 *            undefined for some elements)
 * @param dimensions
 *            the dimensions of the property (per element)
 */
public record GeffPropertyType(
		Class< ? > type,
		boolean isVarLength,
		boolean isOptional,
		Dimensions dimensions )
{

	public int numDimensions()
	{
		return dimensions.numDimensions();
	}

	public GeffPropertyType withOptional( final boolean isOptional )
	{
		return new GeffPropertyType( type, isVarLength, isOptional, dimensions );
	}
}
