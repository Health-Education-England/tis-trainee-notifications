/*
 * The MIT License (MIT)
 *
 * Copyright 2023 Crown Copyright (Health Education England)
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and
 * associated documentation files (the "Software"), to deal in the Software without restriction,
 * including without limitation the rights to use, copy, modify, merge, publish, distribute,
 * sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or
 * substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT
 * NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
 * DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package uk.nhs.tis.trainee.notifications.migration;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static uk.nhs.tis.trainee.notifications.TestContainerConfiguration.MONGODB;
import static uk.nhs.tis.trainee.notifications.model.NotificationStatus.FAILED;
import static uk.nhs.tis.trainee.notifications.model.NotificationStatus.SENT;
import static uk.nhs.tis.trainee.notifications.model.NotificationType.COJ_CONFIRMATION;

import io.awspring.cloud.s3.S3Template;
import io.awspring.cloud.sqs.operations.SqsTemplate;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;
import uk.nhs.tis.trainee.notifications.model.History;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class PopulateNotificationHistoryStatusIntegrationTest {

  @Container
  @ServiceConnection
  private static final MongoDBContainer MONGODB_CONTAINER = new MongoDBContainer(MONGODB)
      .withReplicaSet();

  @MockitoSpyBean
  private MongoTemplate mongoTemplate;

  @MockitoBean
  private S3Template s3Template;

  @MockitoBean
  private SqsTemplate sqsTemplate;

  private PopulateNotificationHistoryStatus migrator;

  @BeforeEach
  void setUp() {
    mongoTemplate.dropCollection(History.class);
    migrator = new PopulateNotificationHistoryStatus(mongoTemplate);
  }

  @Test
  void shouldMigrateHistoryWithEmptyStatus() {
    History history = History.builder()
        .type(COJ_CONFIRMATION)
        .sentAt(Instant.now())
        .readAt(Instant.now().plus(Duration.ofDays(1)))
        .build();
    history = mongoTemplate.save(history);

    migrator.migrate();

    History migratedHistory = mongoTemplate.findById(history.id(), History.class);

    assertThat("Unexpected status.", migratedHistory, notNullValue());
    assertThat("Unexpected status.", migratedHistory.status(), is(SENT));
  }

  @Test
  void shouldNotMigrateHistoryWithPopulatedStatus() {
    History history = History.builder()
        .type(COJ_CONFIRMATION)
        .sentAt(Instant.now())
        .readAt(Instant.now().plus(Duration.ofDays(1)))
        .status(FAILED)
        .build();
    history = mongoTemplate.save(history);

    migrator.migrate();

    History migratedHistory = mongoTemplate.findById(history.id(), History.class);

    assertThat("Unexpected status.", migratedHistory, notNullValue());
    assertThat("Unexpected status.", migratedHistory.status(), is(FAILED));
  }

  @Test
  void rollback() {
    Mockito.clearInvocations(mongoTemplate);
    migrator.rollback();
    verifyNoInteractions(mongoTemplate);
  }
}
