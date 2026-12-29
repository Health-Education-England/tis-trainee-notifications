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

package uk.nhs.tis.trainee.notifications.service;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.awspring.cloud.sqs.operations.SqsTemplate;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;
import uk.nhs.tis.trainee.notifications.DockerImageNames;
import uk.nhs.tis.trainee.notifications.model.UserAccount;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class UserAccountServiceIntegrationTest {

  private static final String PERSON_ID = "40";
  private static final String SUB = "cognito-sub";
  private static final String EMAIL = "Anthony.Gilliam@tis.nhs.uk";

  @Container
  @ServiceConnection
  private static final MongoDBContainer mongoContainer = new MongoDBContainer(
      DockerImageNames.MONGO).withReplicaSet();

  @MockitoBean
  private SqsTemplate sqsTemplate;

  @Autowired
  private UserAccountService service;

  @Autowired
  private MongoTemplate mongoTemplate;

  @AfterEach
  void cleanUp() {
    mongoTemplate.findAllAndRemove(new Query(), UserAccount.class);
  }

  @Test
  void shouldFindStoredAccountByPersonIdSubAndEmail() {
    insertAccount(SUB, EMAIL);

    assertThat("Unexpected IDs.", service.getUserAccountIds(PERSON_ID), is(Set.of(SUB)));
    assertThat("Unexpected email.", service.getUserDetailsById(SUB).email(), is(EMAIL));
    assertThat("Unexpected email.",
        service.getUserDetailsByEmail(EMAIL.toLowerCase()).email(), is(EMAIL));
  }

  @Test
  void shouldNotMatchPartialOrPatternEmail() {
    insertAccount(SUB, EMAIL);

    assertThrows(IllegalArgumentException.class,
        () -> service.getUserDetailsByEmail("Gilliam@tis.nhs.uk"));
    assertThrows(IllegalArgumentException.class, () -> service.getUserDetailsByEmail(".*"));
  }

  private void insertAccount(String sub, String email) {
    mongoTemplate.insert(new UserAccount(UUID.randomUUID(), sub, email, PERSON_ID, "Anthony",
        "Gilliam", null));
  }
}
