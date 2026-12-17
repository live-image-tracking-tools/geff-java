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

import net.imglib2.converter.Converter;
import net.imglib2.converter.RealTypeConverters;
import net.imglib2.type.numeric.RealType;
import net.imglib2.util.Cast;

import java.util.function.Supplier;

/**
 * Exposes information about objects of type {@code O} as a {@code GeffProperty}.
 * <p>
 * The {@link #adapt(Object)} method sets the instance of {@code O} whose information should be reflected.
 * <p>
 * An example of this would be a {@code Vertex} class with a {@code double X}
 * coordinate. The X coordinate could be exposed as a scalar {@code
 * GeffProperty<DoubleType>} using a {@code PropertyAdapter}.
 *
 * @param <O> type of object from which property values should be extracted
 * @param <T> value type of the resulting property
 */
public interface PropertyAdapter<O, T> extends GeffProperty<T> {

    /**
     * Sets the instance of {@code O} whose information should be reflected via this {@code PropertyAdapter}.
     *
     * @param obj the instance to proxy
     * @return {@code this}
     */
    PropertyAdapter<O, T> adapt(O obj);

    default <U> PropertyAdapter<O, U> convert(final Converter<T, U> converter, final Supplier<U> typeSupplier) {
        return new ConvertedPropertyAdapter<>(this, converter, typeSupplier);
    }

    default <U> PropertyAdapter<O, U> convert(final Supplier<U> typeSupplier) {
        final U u = typeSupplier.get();
        if( u.getClass().equals(type().getClass())) {
            return Cast.unchecked(this);
        } else if( u instanceof RealType && type() instanceof RealType) {
            final Converter<?, ?> converter = RealTypeConverters.getConverter(
                    Cast.unchecked(type()),
                    Cast.unchecked(u));
            return new ConvertedPropertyAdapter<>(this, Cast.unchecked(converter), typeSupplier);
        } else {
            throw new IllegalArgumentException("Unsupported types: " +
                    type().getClass().getSimpleName() + ", " +
                    u.getClass().getSimpleName() +
                    " (both must be RealType<?>)");
        }
    }

}
