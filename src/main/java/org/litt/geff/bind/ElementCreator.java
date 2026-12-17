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
package org.litt.geff.bind;

import java.lang.annotation.Annotation;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;

import org.litt.geff.GeffException;
import org.litt.geff.props.GeffProperties;

import static java.lang.invoke.MethodHandles.collectArguments;
import static org.litt.geff.bind.ConstructorBinding.propertyHandle;
import static org.litt.geff.props.ElementType.NODE;

@FunctionalInterface
public interface ElementCreator {
    void createElement(final long index) throws GeffException;

    /**
     * Make an {@code ElementCreator} that binds the {@code builder} method
     * annotated with {@link Construction.NodeConstructor} or {@link
     * Construction.EdgeConstructor} (depending on the {@link
     * GeffProperties#elementType() element type} of {@code properties})
     * to the given {@code properties}.
     */
    static ElementCreator of(final Object builder, final GeffProperties properties)
    // NB: reflection exceptions should be wrapped into GeffBindError once
    // clients no longer rely on the throws clause (see TrackMate's catch clause).
            throws IllegalAccessException, GeffBindError, NoSuchMethodException {

        final Class<? extends Annotation> annotationClass = properties.elementType() == NODE ? Construction.NodeConstructor.class : Construction.EdgeConstructor.class;
        final Method method = Construction.getAnnotatedMethod(builder.getClass(), annotationClass);
        final Construction.ResolvedConstructorParameter[] params = Construction.resolveConstructorParameters(method);

        final MethodHandles.Lookup lk = MethodHandles.lookup();
        MethodHandle mh = lk.unreflect(method).bindTo(builder);
        for (int i = 0; i < params.length; i++) {
            final Construction.ResolvedConstructorParameter param = params[i];
            final MethodHandle supplier = propertyHandle(lk, properties, param);
            mh = collectArguments(mh, 0, supplier);
        }
        final MethodHandle fmh = mh;
        return i -> {
            try {
                properties.elementIndex().set(i);
                fmh.invokeExact();
            } catch (Throwable e) {
                throw new GeffException(e);
            }
        };
    }
}
