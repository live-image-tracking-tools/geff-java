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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

import net.imglib2.type.numeric.IntegerType;
import net.imglib2.util.Cast;

public class GeffProperties {

    private final ElementType elementType;
    private final ElementIndex elementIndex;
    private final long numElements;

    private final GeffProperty<? extends IntegerType<?>> id;
    private final Map<String, GeffProperty<?>> properties;

    public GeffProperties(
            final ElementType elementType,
            final GeffProperty<? extends IntegerType<?>> id,
            final List<GeffProperty<?>> props) {
        this.elementType = elementType;
        this.id = id;
        elementIndex = id.elementIndex();
        numElements = id.numElements();
        properties = new LinkedHashMap<>();
        for (final GeffProperty<?> prop : props) {
            final String identifier = prop.identifier();
            if (identifier.equals(id.identifier()) || properties.containsKey(identifier))
                throw new IllegalArgumentException("Duplicate property identifier: " + identifier);
            if (prop.numElements() != numElements)
                throw new IllegalArgumentException("Number of elements mismatch: " + identifier);
            properties.put(identifier, prop);
        }
    }

    public ElementType elementType() {
        return elementType;
    }

    public long numElements() {
        return numElements;
    }

    // elementIndex should be shared by all properties
    public ElementIndex elementIndex() {
        return elementIndex;
    }

    public <T extends IntegerType<T>> GeffProperty<T> id() {
        return Cast.unchecked(id);
    }

    public Map<String, GeffProperty<?>> properties() {
        return properties;
    }

    @Override
    public String toString() {
        final String nl = System.lineSeparator();
        final String cnl = "," + nl;
        final String props = properties.values().stream().map(p ->
                nl + "    " + p.identifier() + "=" + p
        ).collect(Collectors.joining());
        return "GeffProperties{" + nl +
                "  elementType=" + elementType + cnl +
                "  numElements=" + numElements + cnl +
                "  elementIndex=" + elementIndex + cnl +
                "  id=" + id + cnl +
                "  properties={" + props + "}" + nl +
                '}';
    }

    public void rename(final String identifier, final String newIdentifier) {
		if ( identifier.equals( newIdentifier ) )
			return;
        if (properties.containsKey(newIdentifier))
            throw new IllegalArgumentException("A property with the given identifier \"" + newIdentifier + "\" already exists");
        final GeffProperty<?> property = properties.remove(identifier);
        if (property == null)
            throw new NoSuchElementException("No property \"" + identifier + "\" found");
        properties.put(newIdentifier, new RenamedProperty<>(property, newIdentifier));
    }

    // The typed accessor to the property collection; core API.
    public <T> GeffProperty<T> property(final String identifier) {
        final GeffProperty<?> property = properties.get(identifier);
        if (property == null)
            throw new NoSuchElementException("No property \"" + identifier + "\" found");
        return Cast.unchecked(property);
    }

    // The escape hatch for inserting hand-built or foreign GeffProperty
    // instances that do not come from GeffPropertyWriter or the reader.
    public void put(final GeffProperty<?> property) {
        properties.put(property.identifier(), property);
    }
}
