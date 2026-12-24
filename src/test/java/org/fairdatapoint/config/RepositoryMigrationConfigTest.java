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
package org.fairdatapoint.config;

import org.fairdatateam.rdf.migration.database.RdfMigrationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.data.mongo.MongoDataAutoConfiguration;
import org.springframework.boot.autoconfigure.mongo.MongoAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.core.Is.is;

/**
 * The production profile needs the spring-rdf-migration repository (a MongoRepository outside the application
 * package) for RdfProductionMigrationRunner. Without the registration the FDP does not start in production.
 * No MongoDB server is needed: the client connects lazily.
 */
public class RepositoryMigrationConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MongoAutoConfiguration.class, MongoDataAutoConfiguration.class))
            .withUserConfiguration(RepositoryMigrationConfig.RdfMigrationMongoConfig.class);

    @Test
    public void productionProfileProvidesTheRdfMigrationRepository() {
        runner.withPropertyValues("spring.profiles.active=production")
                .run(context -> {
                    assertThat(context.getStartupFailure() == null, is(true));
                    assertThat(context.getBeansOfType(RdfMigrationRepository.class).size(), is(1));
                });
    }

    @Test
    public void otherProfilesDoNotRegisterMongoRepositories() {
        runner.withPropertyValues("spring.profiles.active=testing")
                .run(context -> assertThat(context.getBeansOfType(RdfMigrationRepository.class).isEmpty(), is(true)));
    }
}
