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
package org.fairdatapoint.service.metadata.enhance;

import org.eclipse.rdf4j.model.BNode;
import org.eclipse.rdf4j.model.IRI;
import org.eclipse.rdf4j.model.Model;
import org.eclipse.rdf4j.model.Value;
import org.eclipse.rdf4j.model.impl.LinkedHashModel;
import org.eclipse.rdf4j.model.impl.SimpleValueFactory;
import org.eclipse.rdf4j.model.vocabulary.DCAT;
import org.eclipse.rdf4j.model.vocabulary.DCTERMS;
import org.eclipse.rdf4j.model.vocabulary.RDF;
import org.eclipse.rdf4j.model.vocabulary.RDFS;
import org.eclipse.rdf4j.model.vocabulary.SKOS;
import org.fairdatapoint.BaseIntegrationTest;
import org.fairdatapoint.entity.resource.ResourceDefinition;
import org.fairdatapoint.service.resource.ResourceDefinitionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.fairdatapoint.util.RdfUtil.getObjectsBy;
import static org.fairdatapoint.util.ValueFactoryHelper.i;
import static org.fairdatapoint.util.ValueFactoryHelper.l;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.core.Is.is;

/**
 * rdfs:label of a stored record is its own dct:title, whatever other titled nodes the document describes (B1).
 * The label logic does not depend on the resource definition; the test database's Dataset definition is used.
 */
public class MetadataEnhancerTest extends BaseIntegrationTest {

    private static final IRI TABLE_GROUP = i("http://www.w3.org/ns/csvw#TableGroup");
    private static final IRI TABLE = i("http://www.w3.org/ns/csvw#Table");
    private static final IRI CSVW_TABLE = i("http://www.w3.org/ns/csvw#table");
    private static final IRI ANALYTICS = i("http://healthdataportal.eu/ns/health#analytics");

    @Autowired
    private MetadataEnhancer metadataEnhancer;

    @Autowired
    private ResourceDefinitionService resourceDefinitionService;

    private List<String> labels(Model model, IRI subject) {
        return getObjectsBy(model, subject, RDFS.LABEL).stream().map(Value::stringValue).toList();
    }

    private ResourceDefinition rd() {
        return resourceDefinitionService.getByUrlPrefix("dataset");
    }

    @Test
    public void csvwWithValueSetTitlesIsLabelledWithItsOwnTitle() {
        // GIVEN: a data dictionary whose value sets (each with a dct:title) come before the TableGroup
        final IRI csvw = i("http://localhost:8088/csvw/b1-test");
        final Model model = new LinkedHashModel();
        for (String vs : List.of("fall_report_fall_type", "fall_report_injury_severity", "question_codes")) {
            final IRI scheme = i("http://stage-healthyageing.eu/fdp/vocab/" + vs);
            model.add(scheme, RDF.TYPE, SKOS.CONCEPT_SCHEME);
            model.add(scheme, DCTERMS.TITLE, l("Vocabulary for " + vs));
        }
        final IRI table = i("urn:uuid:b1-table");
        model.add(table, RDF.TYPE, TABLE);
        model.add(table, DCTERMS.TITLE, l("Fall Report"));
        model.add(csvw, RDF.TYPE, TABLE_GROUP);
        model.add(csvw, DCTERMS.TITLE, l("Fall Report"));
        model.add(csvw, CSVW_TABLE, table);

        // WHEN:
        metadataEnhancer.enhance(model, csvw, rd());

        // THEN:
        assertThat(labels(model, csvw), is(List.of("Fall Report")));
    }

    @Test
    public void datasetWithAnalyticsNodeIsLabelledWithItsOwnTitle() {
        // GIVEN: a dataset with an analytics distribution and child-list titles described before its own title
        final IRI dataset = i("http://localhost:8088/dataset/b1-test");
        final Model model = new LinkedHashModel();
        final IRI container = i("http://localhost:8088/distribution/");
        model.add(container, DCTERMS.TITLE, l("Distributions"));
        final BNode analytics = SimpleValueFactory.getInstance().createBNode();
        model.add(analytics, RDF.TYPE, DCAT.DISTRIBUTION);
        model.add(analytics, DCTERMS.TITLE, l("Analytics report"));
        model.add(dataset, ANALYTICS, analytics);
        model.add(dataset, RDF.TYPE, DCAT.DATASET);
        model.add(dataset, DCTERMS.TITLE, l("STAGE 31700 Observation Dataset (Abacus)"));

        // WHEN:
        metadataEnhancer.enhance(model, dataset, rd());

        // THEN:
        assertThat(labels(model, dataset), is(List.of("STAGE 31700 Observation Dataset (Abacus)")));
    }

    @Test
    public void wrongLabelIsReplacedByTheOwnTitle() {
        // GIVEN: a record sent back with the label a value set gave it before
        final IRI csvw = i("http://localhost:8088/csvw/b1-relabel");
        final Model model = new LinkedHashModel();
        model.add(i("http://localhost/vocab/x"), DCTERMS.TITLE, l("Vocabulary for x"));
        model.add(csvw, DCTERMS.TITLE, l("Daily Routine"));
        model.add(csvw, RDFS.LABEL, l("Vocabulary for x"));

        // WHEN:
        metadataEnhancer.enhance(model, csvw, rd());

        // THEN:
        assertThat(labels(model, csvw), is(List.of("Daily Routine")));
    }
}
