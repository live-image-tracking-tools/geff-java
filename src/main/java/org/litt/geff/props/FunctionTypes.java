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

import java.util.function.Function;

import org.litt.geff.props.Maybe.MaybeString;

// TODO: revise, refactor, rename ...
public class FunctionTypes {

    @FunctionalInterface
    public interface ByteSupplier {
        byte getAsByte();
    }

    @FunctionalInterface
    public interface ShortSupplier {
        short getAsShort();
    }

    @FunctionalInterface
    public interface FloatSupplier {
        float getAsFloat();
    }

    @FunctionalInterface public interface ToByteFunction<T> {
        byte applyAsByte(T value);
    }

    @FunctionalInterface public interface ToShortFunction<T> {
        short applyAsShort(T value);
    }

    @FunctionalInterface public interface ToFloatFunction<T> {
        float applyAsFloat(T value);
    }

    @FunctionalInterface public interface ToBooleanFunction<T> {
        boolean applyAsBoolean(T value);
    }

    /**
     * The boxed, nullable flavor of the scalar accessors. A {@code null}
     * return value declares the property value missing for that element
     * (the writer then stores a {@code missing} mask); a non-null value is
     * stored as-is. This is the standard way to register an optional scalar
     * property: the boxed return type — e.g. {@code Double} rather than
     * {@code double} — is the optionality signal.
     */
    @FunctionalInterface public interface ToNullableByteFunction<T> { Byte apply(T value); }
    @FunctionalInterface public interface ToNullableShortFunction<T> { Short apply(T value); }
    @FunctionalInterface public interface ToNullableIntFunction<T> { Integer apply(T value); }
    @FunctionalInterface public interface ToNullableLongFunction<T> { Long apply(T value); }
    @FunctionalInterface public interface ToNullableFloatFunction<T> { Float apply(T value); }
    @FunctionalInterface public interface ToNullableDoubleFunction<T> { Double apply(T value); }
    @FunctionalInterface public interface ToNullableBooleanFunction<T> { Boolean apply(T value); }

    @FunctionalInterface public interface ToByteArrayFunction<T> extends Function<T, byte[]> {}
    @FunctionalInterface public interface ToShortArrayFunction<T> extends Function<T, short[]> {}
    @FunctionalInterface public interface ToIntArrayFunction<T> extends Function<T, int[]> {}
    @FunctionalInterface public interface ToLongArrayFunction<T> extends Function<T, long[]> {}
    @FunctionalInterface public interface ToFloatArrayFunction<T> extends Function<T, float[]> {}
    @FunctionalInterface public interface ToDoubleArrayFunction<T> extends Function<T, double[]> {}
    @FunctionalInterface public interface ToBooleanArrayFunction<T> extends Function<T, boolean[]> {}


    @FunctionalInterface public interface ToStringFunction<T> extends Function<T, String> {}
    @FunctionalInterface public interface ToMaybeStringFunction<T> extends Function<T, MaybeString> {}

    private FunctionTypes() {
        // don't instantiate
    }
}
