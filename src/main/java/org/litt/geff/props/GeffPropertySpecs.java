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
import java.util.stream.Collectors;

public class GeffPropertySpecs {

    private final ElementType elementType;
    private final GeffPropertySpec id;
    private final Map<String, GeffPropertySpec> properties;

    public GeffPropertySpecs(
            final ElementType elementType,
            final GeffPropertySpec idSpec,
            final List<GeffPropertySpec> specs
    ) {
        this.elementType = elementType;
        this.id = idSpec;
        properties = new LinkedHashMap<>();
        for (final GeffPropertySpec spec : specs) {
            final String identifier = spec.identifier();
            if (identifier.equals(idSpec.identifier()) || properties.containsKey(identifier))
                throw new IllegalArgumentException("Duplicate property identifier: " + identifier);
            properties.put(identifier, spec);
        }
    }

    public ElementType elementType() {
        return elementType;
    }

    public GeffPropertySpec id() {
        return id;
    }

    public Map<String, GeffPropertySpec> properties() {
        return properties;
    }

    @Override
    public String toString() {
        final String nl = System.lineSeparator();
        final String cnl = "," + nl;
        final String props = properties.values().stream().map(p ->
                nl + "    " + p.identifier() + "=" + p
        ).collect(Collectors.joining());
        return "GeffPropertySpecs{" + nl +
                "  elementType=" + elementType + cnl +
                "  id=" + id + cnl +
                "  properties={" + props + "}" + nl +
                '}';
    }
}
