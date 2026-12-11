/**
 * The MIT License
 * Copyright © 2016-2024 FAIR Data Team
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package org.fairdatapoint.entity.metadata;

import org.eclipse.rdf4j.model.IRI;
import org.eclipse.rdf4j.model.Model;
import org.eclipse.rdf4j.model.impl.LinkedHashModel;
import org.eclipse.rdf4j.model.vocabulary.DCTERMS;
import org.eclipse.rdf4j.model.vocabulary.RDF;
import org.eclipse.rdf4j.model.vocabulary.SKOS;
import org.junit.jupiter.api.Test;

import static org.fairdatapoint.util.ValueFactoryHelper.i;
import static org.fairdatapoint.util.ValueFactoryHelper.l;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.core.Is.is;
import static org.hamcrest.core.IsNull.nullValue;

public class MetadataGetterTest {

    private static final IRI CSVW = i("http://localhost/csvw/1");

    private Model csvwWithValueSetsFirst() {
        final Model model = new LinkedHashModel();
        model.add(i("http://localhost/vocab/lsm_q1"), RDF.TYPE, SKOS.CONCEPT_SCHEME);
        model.add(i("http://localhost/vocab/lsm_q1"), DCTERMS.TITLE, l("Vocabulary for lsm_q1"));
        model.add(CSVW, DCTERMS.TITLE, l("Life Space Mobility"));
        return model;
    }

    @Test
    public void getTitleOfSubjectReturnsTheSubjectsOwnTitle() {
        assertThat(MetadataGetter.getTitle(csvwWithValueSetsFirst(), CSVW).stringValue(), is("Life Space Mobility"));
    }

    @Test
    public void getTitleOfSubjectIsNullWithoutOwnTitle() {
        final Model model = new LinkedHashModel();
        model.add(i("http://localhost/other"), DCTERMS.TITLE, l("Other"));
        assertThat(MetadataGetter.getTitle(model, CSVW), is(nullValue()));
    }

    @Test
    public void getTitleWithoutSubjectKeepsReturningTheFirstTitle() {
        // Unchanged behaviour for the callers of getTitle(Model) (dashboard, meta endpoint)
        assertThat(MetadataGetter.getTitle(csvwWithValueSetsFirst()).stringValue(), is("Vocabulary for lsm_q1"));
    }
}
