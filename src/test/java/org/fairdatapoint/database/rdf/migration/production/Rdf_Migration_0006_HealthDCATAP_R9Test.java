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
package org.fairdatapoint.database.rdf.migration.production;

import org.eclipse.rdf4j.model.IRI;
import org.eclipse.rdf4j.model.Model;
import org.eclipse.rdf4j.model.Resource;
import org.eclipse.rdf4j.model.Statement;
import org.eclipse.rdf4j.model.Value;
import org.eclipse.rdf4j.model.impl.LinkedHashModel;
import org.eclipse.rdf4j.model.util.Models;
import org.eclipse.rdf4j.model.vocabulary.DCTERMS;
import org.eclipse.rdf4j.repository.Repository;
import org.eclipse.rdf4j.repository.RepositoryConnection;
import org.eclipse.rdf4j.repository.sail.SailRepository;
import org.eclipse.rdf4j.rio.RDFFormat;
import org.eclipse.rdf4j.sail.memory.MemoryStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.eclipse.rdf4j.model.util.Values.bnode;
import static org.eclipse.rdf4j.model.util.Values.literal;
import static org.fairdatapoint.util.ValueFactoryHelper.i;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.core.Is.is;

public class Rdf_Migration_0006_HealthDCATAP_R9Test {

    private static final String R7 = "http://healthdataportal.eu/ns/health#";
    private static final String R9 = "https://data.health.europa.eu/healthdcat-ap/ns/health/";
    private static final String NAL = "https://hdeu-dcat.data.health.europa.eu/resource/authority/";
    private static final List<String> OLD = List.of(R7, "http://www.w3.org/ns/csvw#titles",
            "https://hdeu-dcat.acceptance.data.health.europa.eu/", "http://13.81.34.152:1101/");

    private static final IRI DATASET = i("http://localhost:8088/dataset/r7");
    private static final IRI CSVW = i("http://localhost:8088/csvw/r7");
    private static final IRI CUSTODIAN = i("http://example.org/custodian");
    private static final IRI CUSTODIAN_OF = i("http://data.europa.eu/930/custodian");
    private static final IRI TRUSTED = i(R9 + "trustedHealthDataHolder");

    private final Repository main = new SailRepository(new MemoryStore());
    private final Repository drafts = new SailRepository(new MemoryStore());
    private final Rdf_Migration_0006_HealthDCATAP_R9 migration =
            new Rdf_Migration_0006_HealthDCATAP_R9(main, drafts);

    @BeforeEach
    public void setup() throws Exception {
        for (Repository repository : List.of(main, drafts)) {
            repository.init();
            try (RepositoryConnection conn = repository.getConnection();
                 InputStream data = getClass().getResourceAsStream("healthdcatap-r7.trig")) {
                conn.add(data, "", RDFFormat.TRIG);
            }
        }
    }

    @AfterEach
    public void cleanup() {
        main.shutDown();
        drafts.shutDown();
    }

    private Model content(Repository repository) {
        try (RepositoryConnection conn = repository.getConnection()) {
            return new LinkedHashModel(conn.getStatements(null, null, null).stream().toList());
        }
    }

    private boolean isOld(Value value) {
        return value.isIRI() && OLD.stream().anyMatch(value.stringValue()::startsWith);
    }

    private long countOld(Model model) {
        return model.stream()
                .flatMap(st -> Stream.of(st.getSubject(), st.getPredicate(), st.getObject()))
                .filter(this::isOld)
                .count();
    }

    private void add(Repository repository, Resource subject, IRI predicate, Value object, IRI graph) {
        try (RepositoryConnection conn = repository.getConnection()) {
            conn.add(subject, predicate, object, graph);
        }
    }

    @Test
    public void mainAndDraftsStoreAreRewritten() {
        // GIVEN:
        assertThat(countOld(content(main)) > 0, is(true));
        assertThat(countOld(content(drafts)) > 0, is(true));

        // WHEN:
        migration.runMigration();

        // THEN:
        for (Repository repository : List.of(main, drafts)) {
            final Model model = content(repository);
            assertThat(countOld(model), is(0L));
            assertThat(model.contains(DATASET, i(R9 + "hasVariables"), CSVW, DATASET), is(true));
            assertThat(model.contains(DATASET, i(R9 + "hasStructuredData"), literal(true), DATASET), is(true));
            assertThat(model.contains(null, i("http://www.w3.org/ns/csvw#title"), literal("Participant", "en"), CSVW),
                    is(true));
            // vocabulary IRIs as object and as subject, from both old hosts
            assertThat(model.contains(DATASET, i(R9 + "healthCategory"), i(NAL + "healthcategories/RQSH"), DATASET),
                    is(true));
            assertThat(model.contains(DATASET, i(R9 + "healthTheme"), i(NAL + "health-theme/LIFECOURSE_HEALTH"),
                    DATASET), is(true));
            assertThat(model.filter(i(NAL + "healthcategories/RQSH"), null, null, DATASET).size(), is(2));
            assertThat(model.filter(i(NAL + "health-theme/LIFECOURSE_HEALTH"), null, null, DATASET).size(), is(2));
            assertThat(model.filter(null, null, i(NAL + "coding-system"), DATASET).size(), is(1));
        }
    }

    @Test
    public void otherStatementsAreUnchanged() {
        // GIVEN:
        final List<Statement> before = content(main).stream()
                .filter(st -> Stream.of(st.getSubject(), st.getPredicate(), st.getObject()).noneMatch(this::isOld))
                .toList();
        final int size = content(main).size();

        // WHEN:
        migration.runMigration();

        // THEN: the same statements in the same graphs, and one new statement (the flag of the custodian)
        final Model after = content(main);
        assertThat(after.containsAll(before), is(true));
        assertThat(after.size(), is(size + 1));
        assertThat(after.contexts(), is(Set.of(DATASET, CSVW)));
    }

    @Test
    public void custodianIsNotTrustedByDefault() {
        // WHEN:
        migration.runMigration();

        // THEN: only the custodian gets the flag, not the other agents
        final Model flags = content(main).filter(null, TRUSTED, null);
        assertThat(flags.size(), is(1));
        assertThat(flags.contains(CUSTODIAN, TRUSTED, literal(false), DATASET), is(true));
    }

    @Test
    public void blankCustodianAndCustodianPerRecordGetTheFlag() {
        // GIVEN: a second dataset with the same custodian and a third one with an unnamed custodian
        final IRI second = i("http://localhost:8088/dataset/second");
        final IRI third = i("http://localhost:8088/dataset/third");
        final Resource unnamed = bnode();
        add(main, second, CUSTODIAN_OF, CUSTODIAN, second);
        add(main, third, CUSTODIAN_OF, unnamed, third);
        add(main, unnamed, DCTERMS.DESCRIPTION, literal("unnamed"), third);

        // WHEN:
        migration.runMigration();

        // THEN:
        final Model model = content(main);
        assertThat(model.contains(CUSTODIAN, TRUSTED, literal(false), second), is(true));
        final Resource custodian = Models.objectResource(model.filter(third, CUSTODIAN_OF, null)).orElseThrow();
        assertThat(model.contains(custodian, TRUSTED, literal(false), third), is(true));
        assertThat(model.contains(custodian, DCTERMS.DESCRIPTION, literal("unnamed"), third), is(true));
    }

    @Test
    public void existingFlagIsKept() {
        // GIVEN:
        add(main, CUSTODIAN, TRUSTED, literal(true), DATASET);

        // WHEN:
        migration.runMigration();

        // THEN:
        final Model flags = content(main).filter(CUSTODIAN, TRUSTED, null);
        assertThat(flags.size(), is(1));
        assertThat(flags.contains(CUSTODIAN, TRUSTED, literal(true), DATASET), is(true));
    }

    @Test
    public void secondRunChangesNothing() {
        // GIVEN:
        migration.runMigration();
        final Model mainOnce = content(main);
        final Model draftsOnce = content(drafts);

        // WHEN:
        migration.runMigration();

        // THEN:
        assertThat(content(main).equals(mainOnce), is(true));
        assertThat(content(drafts).equals(draftsOnce), is(true));
    }

    @Test
    public void emptyStoresStayEmpty() {
        // GIVEN:
        for (Repository repository : List.of(main, drafts)) {
            try (RepositoryConnection conn = repository.getConnection()) {
                conn.clear();
            }
        }

        // WHEN:
        migration.runMigration();

        // THEN:
        assertThat(content(main).isEmpty(), is(true));
        assertThat(content(drafts).isEmpty(), is(true));
    }
}
