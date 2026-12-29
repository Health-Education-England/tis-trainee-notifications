/*
 * The MIT License (MIT)
 *
 * Copyright 2025 Crown Copyright (Health Education England)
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

package uk.nhs.tis.trainee.notifications.event;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.nhs.tis.trainee.notifications.model.LocalOfficeContactType.LTFT;
import static uk.nhs.tis.trainee.notifications.model.LocalOfficeContactType.LTFT_SUPPORT;
import static uk.nhs.tis.trainee.notifications.model.LocalOfficeContactType.SUPPORTED_RETURN_TO_TRAINING;
import static uk.nhs.tis.trainee.notifications.model.LocalOfficeContactType.TSS_SUPPORT;
import static uk.nhs.tis.trainee.notifications.model.NotificationType.LTFT_ADMIN_UNSUBMITTED;
import static uk.nhs.tis.trainee.notifications.model.NotificationType.LTFT_APPROVED_TPD;
import static uk.nhs.tis.trainee.notifications.model.NotificationType.LTFT_SUBMITTED;
import static uk.nhs.tis.trainee.notifications.model.TraineeType.SPECIALTY;

import io.awspring.cloud.s3.S3Template;
import io.awspring.cloud.sqs.operations.SqsTemplate;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.localstack.LocalStackContainer;
import org.testcontainers.mongodb.MongoDBContainer;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import uk.nhs.tis.trainee.notifications.DockerImageNames;
import uk.nhs.tis.trainee.notifications.dto.LtftUpdateEvent;
import uk.nhs.tis.trainee.notifications.dto.UserDetails;
import uk.nhs.tis.trainee.notifications.event.LtftListener.Contact;
import uk.nhs.tis.trainee.notifications.model.History;
import uk.nhs.tis.trainee.notifications.model.History.RecipientInfo;
import uk.nhs.tis.trainee.notifications.model.History.TemplateInfo;
import uk.nhs.tis.trainee.notifications.model.LocalOfficeContactType;
import uk.nhs.tis.trainee.notifications.model.MessageType;
import uk.nhs.tis.trainee.notifications.model.NotificationStatus;
import uk.nhs.tis.trainee.notifications.model.NotificationType;
import uk.nhs.tis.trainee.notifications.service.EmailService;
import uk.nhs.tis.trainee.notifications.service.EventBroadcastService;
import uk.nhs.tis.trainee.notifications.service.LtftService;
import uk.nhs.tis.trainee.notifications.service.MessageSendingService;
import uk.nhs.tis.trainee.notifications.service.NotificationService;
import uk.nhs.tis.trainee.notifications.service.UserAccountService;

@SpringBootTest
@Testcontainers
@ActiveProfiles("test")
class LtftListenerIntegrationTest {

  private static final String USER_ID = UUID.randomUUID().toString();
  private static final String EMAIL = "anthony.gilliam@tis.nhs.uk";
  private static final String TITLE = "Dr";
  private static final String FAMILY_NAME = "Gilliam";
  private static final String GIVEN_NAME = "Anthony";
  private static final String GMC = "111111";

  private static final String LTFT_NAME = "ltft_name";
  private static final Instant TIMESTAMP = Instant.parse("2025-03-15T10:00:00Z");
  private static final String FORM_REF = "ltft_47165_001";
  private static final String MANAGING_DEANERY = "North West";
  private static final String MODIFIED_BY_NAME = "Anne Other";
  private static final String TPD_NAME = "Mr TPD";
  private static final String TPD_EMAIL = "tpd@email.nhs";
  private static final Boolean EXCEPTIONAL = true;
  private static final LocalDate EXCEPTIONAL_DATE = LocalDate.parse("2026-04-03");
  private static final String EXCEPTIONAL_REASON = "Exceptional reason";
  private static final String STATUS_REASON = "changePercentage";
  private static final String STATUS_REASON_TEXT = "Change WTE percentage";

  private static final String LTFT_UPDATED_QUEUE = UUID.randomUUID().toString();
  private static final String LTFT_UPDATED_TPD_QUEUE = UUID.randomUUID().toString();
  private static final String LTFT_UPDATED_ASSIGNMENT_QUEUE = UUID.randomUUID().toString();
  private static final Set<LocalOfficeContactType> EXPECTED_CONTACTS = Set.of(LTFT, LTFT_SUPPORT,
      SUPPORTED_RETURN_TO_TRAINING, TSS_SUPPORT);

  @Container
  @ServiceConnection
  private static final MongoDBContainer mongoContainer = new MongoDBContainer(
      DockerImageNames.MONGO).withReplicaSet();

  @Container
  @ServiceConnection
  private static final GenericContainer<?> redisContainer = new GenericContainer<>(
      DockerImageNames.REDIS).withExposedPorts(6379);

  @Container
  private static final LocalStackContainer localstack = new LocalStackContainer(
      DockerImageNames.LOCALSTACK)
      .withServices(SqsClient.SERVICE_NAME);

  @DynamicPropertySource
  private static void overrideProperties(DynamicPropertyRegistry registry) {
    registry.add("application.queues.ltft-updated", () -> LTFT_UPDATED_QUEUE);
    registry.add("application.queues.ltft-updated-tpd", () -> LTFT_UPDATED_TPD_QUEUE);
    registry.add("application.queues.ltft-updated-assignment",
        () -> LTFT_UPDATED_ASSIGNMENT_QUEUE);
    registry.add("application.email.enabled", () -> true);
    registry.add("application.domain", () -> URI.create("https://test.test.test"));
    registry.add("application.ltft.assignment-cooldown", () -> "PT3S");

    registry.add("spring.cloud.aws.region.static", localstack::getRegion);
    registry.add("spring.cloud.aws.credentials.access-key", localstack::getAccessKey);
    registry.add("spring.cloud.aws.credentials.secret-key", localstack::getSecretKey);
    registry.add("spring.cloud.aws.sqs.endpoint",
        () -> localstack.getEndpoint().toString());
    registry.add("spring.cloud.aws.sqs.enabled", () -> true);
  }

  @BeforeAll
  static void setUpBeforeAll() throws IOException, InterruptedException {
    localstack.execInContainer("awslocal sqs create-queue --queue-name", LTFT_UPDATED_QUEUE);
    localstack.execInContainer("awslocal sqs create-queue --queue-name", LTFT_UPDATED_TPD_QUEUE);
    localstack.execInContainer("awslocal sqs create-queue --queue-name",
        LTFT_UPDATED_ASSIGNMENT_QUEUE);
  }

  @MockitoBean
  private JavaMailSender mailSender;

  @MockitoBean
  private MessageSendingService messageService;

  @MockitoBean
  private NotificationService notificationService;

  @MockitoBean
  private UserAccountService userAccountService;

  @MockitoBean
  private S3Template s3Template;

  @MockitoBean
  private EventBroadcastService eventBroadcastService;

  @Autowired
  private EmailService emailService;

  @Autowired
  private LtftListener listener;

  @Autowired
  private SqsTemplate sqsTemplate;

  @Autowired
  private MongoTemplate mongoTemplate;

  @Autowired
  private RedisTemplate<String, String> redisTemplate;

  private String traineeId;

  @BeforeEach
  void setUp() {
    when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
    traineeId = UUID.randomUUID().toString();
    when(userAccountService.getUserAccountIds(traineeId)).thenReturn(Set.of(USER_ID));
  }

  @AfterEach
  void cleanUp() {
    mongoTemplate.findAllAndRemove(new Query(), History.class);
    Set<String> cooldownKeys = redisTemplate.keys(
        LtftService.ASSIGNMENT_COOLDOWN_KEY_PREFIX + "*");
    if (cooldownKeys != null && !cooldownKeys.isEmpty()) {
      redisTemplate.delete(cooldownKeys);
    }
    reset(mailSender);
    when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      APPROVED     | LTFT_APPROVED          | TRAINEE
      REJECTED     | LTFT_REJECTED          | TRAINEE
      SUBMITTED    | LTFT_SUBMITTED         | TRAINEE
      SUBMITTED    | LTFT_SUBMITTED         | ADMIN
      UNDER_REVIEW | LTFT_UNDER_REVIEW      | TRAINEE
      UNSUBMITTED  | LTFT_UNSUBMITTED       | TRAINEE
      UNSUBMITTED  | LTFT_ADMIN_UNSUBMITTED | ADMIN
      WITHDRAWN    | LTFT_WITHDRAWN         | TRAINEE
      Other-Status | LTFT_UPDATED           | TRAINEE
      """)
  void shouldSendDefaultNotificationsWhenTemplateVariablesNull(String state, NotificationType type,
      String modifiedByRole) throws Exception {
    when(userAccountService.getUserDetailsById(USER_ID)).thenReturn(
        new UserDetails(true, EMAIL, TITLE, null, null, GMC));

    String eventString = """
        {
          "traineeTisId": "%s",
          "status": {
            "current" : {
              "state": "%s",
              "detail" : {
              },
              "modifiedBy": {
                "role": "%s"
              }
            }
          }
        }
        """.formatted(traineeId, state, modifiedByRole);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    MimeMessage message = messageCaptor.getValue();
    Document content = Jsoup.parse((String) message.getContent());

    String templateName = (type == LTFT_SUBMITTED && modifiedByRole.equals("ADMIN"))
        ? "ltft-admin-updated" : type.getTemplateName();
    URL resource = getClass().getResource("/email/" + templateName + "-minimal.html");
    assertThat("Expected email template resource.", resource, notNullValue());
    Document expectedContent = Jsoup.parse(Paths.get(resource.toURI()).toFile());
    assertThat("Unexpected content.", content.html(), is(expectedContent.html()));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      APPROVED     | LTFT_APPROVED          | TRAINEE
      REJECTED     | LTFT_REJECTED          | TRAINEE
      SUBMITTED    | LTFT_SUBMITTED         | TRAINEE
      SUBMITTED    | LTFT_SUBMITTED         | ADMIN
      UNDER_REVIEW | LTFT_UNDER_REVIEW      | TRAINEE
      UNSUBMITTED  | LTFT_UNSUBMITTED       | TRAINEE
      UNSUBMITTED  | LTFT_ADMIN_UNSUBMITTED | ADMIN
      WITHDRAWN    | LTFT_WITHDRAWN         | TRAINEE
      Other-Status | LTFT_UPDATED           | TRAINEE
      """)
  void shouldSendDefaultNotificationsWhenTemplateVariablesEmpty(String state, NotificationType type,
      String modifiedByRole) throws Exception {
    when(userAccountService.getUserDetailsById(USER_ID)).thenReturn(
        new UserDetails(true, EMAIL, TITLE, "", "", GMC));

    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "",
          "formName": "",
          "personalDetails": {
            "gmcNumber": ""
          },
          "programmeMembership": {
            "name": "",
            "managingDeanery": "",
            "startDate": "",
            "wte": ""
          },
          "change": {
            "endDate": "",
            "wte": ""
          },
          "status": {
            "current" : {
              "state": "%s",
              "timestamp": "",
              "detail" : {
                "reason": "",
                "message": ""
              },
               "modifiedBy": {
                "name": "",
                "role": "%s"
              }
            }
          }
        }
        """.formatted(traineeId, state, modifiedByRole);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    MimeMessage message = messageCaptor.getValue();
    Document content = Jsoup.parse((String) message.getContent());

    String templateName = (type == LTFT_SUBMITTED && modifiedByRole.equals("ADMIN"))
        ? "ltft-admin-updated" : type.getTemplateName();
    URL resource = getClass().getResource("/email/" + templateName + "-minimal.html");
    assertThat("Expected email template resource.", resource, notNullValue());
    Document expectedContent = Jsoup.parse(Paths.get(resource.toURI()).toFile());
    assertThat("Unexpected content.", content.html(), is(expectedContent.html()));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      APPROVED     | LTFT_APPROVED          | TRAINEE
      REJECTED     | LTFT_REJECTED          | TRAINEE
      SUBMITTED    | LTFT_SUBMITTED         | TRAINEE
      SUBMITTED    | LTFT_SUBMITTED         | ADMIN
      UNDER_REVIEW | LTFT_UNDER_REVIEW      | TRAINEE
      UNSUBMITTED  | LTFT_UNSUBMITTED       | TRAINEE
      UNSUBMITTED  | LTFT_ADMIN_UNSUBMITTED | ADMIN
      WITHDRAWN    | LTFT_WITHDRAWN         | TRAINEE
      """)
  void shouldSendFullyTailoredNotificationsWhenAllTemplateVariablesAvailableAndUrlContacts(
      String state, NotificationType type, String modifiedByRole) throws Exception {
    when(userAccountService.getUserDetailsById(USER_ID)).thenReturn(
        new UserDetails(true, EMAIL, TITLE, FAMILY_NAME, GIVEN_NAME, GMC));

    when(notificationService.getOwnerContactList(MANAGING_DEANERY, SPECIALTY)).thenReturn(
        EXPECTED_CONTACTS.stream()
            .map(ct -> Map.of(
                "contact", "https://test/" + ct,
                "contactTypeName", ct.getContactTypeName()
            ))
            .toList());
    when(notificationService.getOwnerContact(any(), any(), eq(TSS_SUPPORT),
        eq(""))).thenCallRealMethod();
    when(notificationService.getHrefTypeForContact(any())).thenCallRealMethod();

    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "ltft_47165_001",
          "formName": "form_name",
          "personalDetails": {
            "gmcNumber": "1234567"
          },
          "programmeMembership": {
            "name": "General Practice",
            "managingDeanery": "%s",
            "wte": 1.0
          },
          "change": {
            "startDate": "2025-04-03",
            "wte": 0.5
          },
          "status": {
            "current" : {
              "state": "%s",
              "timestamp": "2026-05-04T01:02:03.004Z",
              "detail" : {
                "reason": "%s",
                "message": "some detail"
              },
              "modifiedBy": {
                "name": "Anne Other",
                "role": "%s"
              }
            }
          }
        }
        """.formatted(traineeId, MANAGING_DEANERY, state, STATUS_REASON, modifiedByRole);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    MimeMessage message = messageCaptor.getValue();
    Document content = Jsoup.parse((String) message.getContent());

    String templateName = (type == LTFT_SUBMITTED && modifiedByRole.equals("ADMIN"))
        ? "ltft-admin-updated" : type.getTemplateName();
    URL resource = getClass().getResource(
        "/email/" + templateName + "-full-url-contacts.html");
    assertThat("Expected email template resource.", resource, notNullValue());
    Document expectedContent = Jsoup.parse(Paths.get(resource.toURI()).toFile());
    assertThat("Unexpected content.", content.html(), is(expectedContent.html()));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      APPROVED     | LTFT_APPROVED          | TRAINEE
      REJECTED     | LTFT_REJECTED          | TRAINEE
      SUBMITTED    | LTFT_SUBMITTED         | TRAINEE
      SUBMITTED    | LTFT_SUBMITTED         | ADMIN
      UNDER_REVIEW | LTFT_UNDER_REVIEW      | TRAINEE
      UNSUBMITTED  | LTFT_UNSUBMITTED       | TRAINEE
      UNSUBMITTED  | LTFT_ADMIN_UNSUBMITTED | ADMIN
      WITHDRAWN    | LTFT_WITHDRAWN         | TRAINEE
      """)
  void shouldSendFullyTailoredNotificationsWhenAllTemplateVariablesAvailableAndEmailContacts(
      String state, NotificationType type, String modifiedByRole) throws Exception {
    when(userAccountService.getUserDetailsById(USER_ID)).thenReturn(
        new UserDetails(true, EMAIL, TITLE, FAMILY_NAME, GIVEN_NAME, GMC));

    when(notificationService.getOwnerContactList(MANAGING_DEANERY, SPECIALTY)).thenReturn(
        EXPECTED_CONTACTS.stream()
            .map(ct -> Map.of(
                "contact", ct + "@example.com",
                "contactTypeName", ct.getContactTypeName()
            ))
            .toList());
    when(notificationService.getOwnerContact(any(), any(), eq(TSS_SUPPORT),
        eq(""))).thenCallRealMethod();
    when(notificationService.getHrefTypeForContact(any())).thenCallRealMethod();

    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "ltft_47165_001",
          "formName": "form_name",
          "personalDetails": {
            "gmcNumber": "1234567"
          },
          "programmeMembership": {
            "name": "General Practice",
            "managingDeanery": "%s",
            "wte": 1.0
          },
          "change": {
            "startDate": "2025-04-03",
            "wte": 0.5
          },
          "status": {
            "current" : {
              "state": "%s",
              "timestamp": "2026-05-04T01:02:03.004Z",
              "detail" : {
                "reason": "%s",
                "message": "some detail"
              },
              "modifiedBy": {
                "name": "Anne Other",
                "role": "%s"
              }
            }
          }
        }
        """.formatted(traineeId, MANAGING_DEANERY, state, STATUS_REASON, modifiedByRole);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    MimeMessage message = messageCaptor.getValue();
    Document content = Jsoup.parse((String) message.getContent());

    String templateName = (type == LTFT_SUBMITTED && modifiedByRole.equals("ADMIN"))
        ? "ltft-admin-updated" : type.getTemplateName();
    URL resource = getClass().getResource(
        "/email/" + templateName + "-full-email-contacts.html");
    assertThat("Expected email template resource.", resource, notNullValue());
    Document expectedContent = Jsoup.parse(Paths.get(resource.toURI()).toFile());
    assertThat("Unexpected content.", content.html(), is(expectedContent.html()));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      Other-Status | LTFT_UPDATED
      """)
  void shouldSendFullyTailoredNotificationsWhenAllTemplateVariablesAvailableAndNoContacts(
      String state, NotificationType type) throws Exception {
    when(userAccountService.getUserDetailsById(USER_ID)).thenReturn(
        new UserDetails(true, EMAIL, TITLE, FAMILY_NAME, GIVEN_NAME, GMC));

    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "ltft_47165_001",
          "formName": "form_name",
          "personalDetails": {
            "gmcNumber": "1234567"
          },
          "programmeMembership": {
            "name": "General Practice",
            "managingDeanery": "%s",
            "startDate": "2025-04-03",
            "wte": 1.0
          },
          "change": {
            "endDate": "2027-06-05",
            "wte": 0.5
          },
          "status": {
            "current" : {
              "state": "%s",
              "timestamp": "2026-05-04T01:02:03.004Z",
              "detail" : {
                "reason": "%s",
                "message": "some detail"
              }
            }
          }
        }
        """.formatted(traineeId, MANAGING_DEANERY, state, STATUS_REASON);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    MimeMessage message = messageCaptor.getValue();
    Document content = Jsoup.parse((String) message.getContent());

    URL resource = getClass().getResource("/email/" + type.getTemplateName() + "-full.html");
    assertThat("Expected email template resource.", resource, notNullValue());
    Document expectedContent = Jsoup.parse(Paths.get(resource.toURI()).toFile());
    assertThat("Unexpected content.", content.html(), is(expectedContent.html()));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      APPROVED     | LTFT_APPROVED          | v1.0.3
      REJECTED     | LTFT_REJECTED          | v1.0.0
      SUBMITTED    | LTFT_SUBMITTED         | v1.1.1
      UNDER_REVIEW | LTFT_UNDER_REVIEW      | v1.0.0
      UNSUBMITTED  | LTFT_UNSUBMITTED       | v1.0.0
      UNSUBMITTED  | LTFT_ADMIN_UNSUBMITTED | v1.0.0
      WITHDRAWN    | LTFT_WITHDRAWN         | v1.0.0
      Other-Status | LTFT_UPDATED           | v1.0.0
      """)
  void shouldStoreNotificationHistoryWhenMessageSent(String state, NotificationType type,
      String expectedVersion) {
    when(userAccountService.getUserDetailsById(USER_ID)).thenReturn(
        new UserDetails(true, EMAIL, TITLE, FAMILY_NAME, GIVEN_NAME, GMC));

    when(notificationService.getOwnerContactList(MANAGING_DEANERY, SPECIALTY)).thenReturn(
        EXPECTED_CONTACTS.stream()
            .map(ct -> Map.of(
                "contact", "https://test/" + ct,
                "contactTypeName", ct.getContactTypeName()
            ))
            .toList());
    when(notificationService.getOwnerContact(any(), any(), eq(TSS_SUPPORT),
        eq(""))).thenCallRealMethod();
    when(notificationService.getHrefTypeForContact(any())).thenCallRealMethod();

    String modifiedByRole = type == LTFT_ADMIN_UNSUBMITTED ? "ADMIN" : "TRAINEE";
    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "%s",
          "formName": "%s",
          "programmeMembership": {
            "managingDeanery": "%s"
          },
          "status": {
            "current" : {
              "state": "%s",
              "timestamp": "%s",
              "detail" : {
                "reason": "%s",
                "message": "some detail"
              },
              "modifiedBy": {
                "name": "%s",
                "role": "%s"
              }
            }
          }
        }
        """.formatted(traineeId, FORM_REF, LTFT_NAME, MANAGING_DEANERY, state, TIMESTAMP,
        STATUS_REASON, MODIFIED_BY_NAME, modifiedByRole);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_QUEUE, eventJson);

    Criteria criteria = Criteria.where("recipient.id").is(traineeId);
    Query query = Query.query(criteria);
    List<History> histories = new ArrayList<>();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> {
          List<History> found = mongoTemplate.find(query, History.class);
          assertThat("Unexpected history count.", found.size(), is(1));
          histories.addAll(found);
        });

    History history = histories.get(0);
    assertThat("Unexpected notification id.", history.id(), notNullValue());
    assertThat("Unexpected notification type.", history.type(), is(type));
    assertThat("Unexpected sent at.", history.sentAt(), notNullValue());

    RecipientInfo recipient = history.recipient();
    assertThat("Unexpected recipient id.", recipient.id(), is(traineeId));
    assertThat("Unexpected message type.", recipient.type(), is(MessageType.EMAIL));
    assertThat("Unexpected contact.", recipient.contact(), is(EMAIL));

    TemplateInfo templateInfo = history.template();
    assertThat("Unexpected template name.", templateInfo.name(), is(type.getTemplateName()));
    assertThat("Unexpected template version.", templateInfo.version(), is(expectedVersion));

    Map<String, Object> storedVariables = templateInfo.variables();
    assertThat("Unexpected template variable count.", storedVariables.size(), is(7));
    assertThat("Unexpected template variable.", storedVariables.get("familyName"), is(FAMILY_NAME));
    assertThat("Unexpected template variable.", storedVariables.get("givenName"), is(GIVEN_NAME));

    LtftUpdateEvent event = (LtftUpdateEvent) storedVariables.get("var");
    assertThat("Unexpected trainee ID.", event.getTraineeId(), is(traineeId));
    assertThat("Unexpected form ref.", event.getFormRef(), is(FORM_REF));
    assertThat("Unexpected form name.", event.getFormName(), is(LTFT_NAME));
    assertThat("Unexpected state.", event.getState(), is(state));
    assertThat("Unexpected timestamp.", event.getTimestamp(), is(TIMESTAMP));
    assertThat("Unexpected status reason.", event.getStateDetail().reason(),
        is(STATUS_REASON_TEXT));
    assertThat("Unexpected modified by name.", event.getModifiedBy().name(),
        is(MODIFIED_BY_NAME));
    assertThat("Unexpected modified by role.", event.getModifiedBy().role(),
        is(modifiedByRole));

    Map<String, Contact> contacts = (Map<String, Contact>) storedVariables.get("contacts");
    assertThat("Unexpected contact count.", contacts.keySet(), hasSize(4));
    EXPECTED_CONTACTS.forEach(ct -> {
      Contact contact = contacts.get(ct.name());
      assertThat("Unexpected contact link.", contact.contact(), is("https://test/" + ct));
      assertThat("Unexpected contact HREF type.", contact.type(), is("url"));
    });
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      APPROVED  | LTFT_APPROVED_TPD
      REJECTED  | LTFT_REJECTED_TPD
      SUBMITTED | LTFT_SUBMITTED_TPD
      """)
  void shouldSendFullyTailoredTpdNotificationWhenAllTemplateVariablesAvailableAndUrlContacts(
      String state, NotificationType type) throws Exception {
    when(userAccountService.getUserDetailsById(USER_ID)).thenReturn(
        new UserDetails(true, EMAIL, TITLE, FAMILY_NAME, GIVEN_NAME, GMC));

    when(notificationService.getOwnerContactList(MANAGING_DEANERY, SPECIALTY)).thenReturn(
        EXPECTED_CONTACTS.stream()
            .map(ct -> Map.of(
                "contact", "https://test/" + ct,
                "contactTypeName", ct.getContactTypeName()
            ))
            .toList());
    when(notificationService.getOwnerContact(any(), any(), eq(TSS_SUPPORT),
        eq(""))).thenCallRealMethod();
    when(notificationService.getHrefTypeForContact(any())).thenCallRealMethod();

    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "ltft_47165_001",
          "formName": "form_name",
          "personalDetails": {
            "gmcNumber": "1234567"
          },
          "programmeMembership": {
            "name": "General Practice",
            "startDate": "2025-01-03",
            "managingDeanery": "%s",
            "wte": 1.0
          },
          "change": {
            "startDate": "2025-04-03",
            "wte": 0.5
          },
          "reasons": {
            "selected": [
            "Training / career development",
            "Non-medical development"
            ],
            "otherDetail": "",
            "supportingInformation": "some supporting information"
          },
          "status": {
            "current" : {
              "state": "%s",
              "timestamp": "2026-05-04T01:02:03.004Z"
            }
          },
          "discussions": {
            "tpdName": "%s",
            "tpdEmail": "%s"
          }
        }
        """.formatted(traineeId, MANAGING_DEANERY, state, TPD_NAME, TPD_EMAIL);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_TPD_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    MimeMessage message = messageCaptor.getValue();
    Document content = Jsoup.parse((String) message.getContent());

    URL resource = getClass().getResource(
        "/email/" + type.getTemplateName() + "-full-url-contacts.html");
    assertThat("Expected email template resource.", resource, notNullValue());
    Document expectedContent = Jsoup.parse(Paths.get(resource.toURI()).toFile());
    assertThat("Unexpected content.", content.html(), is(expectedContent.html()));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      APPROVED  | LTFT_APPROVED_TPD
      REJECTED  | LTFT_REJECTED_TPD
      SUBMITTED | LTFT_SUBMITTED_TPD
      """)
  void shouldSendFullyTailoredTpdNotificationWhenAllTemplateVariablesAvailableAndEmailContacts(
      String state, NotificationType type) throws Exception {
    when(userAccountService.getUserDetailsById(USER_ID)).thenReturn(
        new UserDetails(true, EMAIL, TITLE, FAMILY_NAME, GIVEN_NAME, GMC));

    when(notificationService.getOwnerContactList(MANAGING_DEANERY, SPECIALTY)).thenReturn(
        EXPECTED_CONTACTS.stream()
            .map(ct -> Map.of(
                "contact", ct + "@example.com",
                "contactTypeName", ct.getContactTypeName()
            ))
            .toList());
    when(notificationService.getOwnerContact(any(), any(), eq(TSS_SUPPORT),
        eq(""))).thenCallRealMethod();
    when(notificationService.getHrefTypeForContact(any())).thenCallRealMethod();

    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "ltft_47165_001",
          "formName": "form_name",
          "personalDetails": {
            "gmcNumber": "1234567"
          },
          "programmeMembership": {
            "name": "General Practice",
            "startDate": "2025-01-03",
            "managingDeanery": "%s",
            "wte": 1.0
          },
          "change": {
            "startDate": "2025-04-03",
            "wte": 0.5
          },
          "reasons": {
            "selected": [
            "Training / career development",
            "other"
            ],
            "otherDetail": "I just need a break from training",
            "supportingInformation": "some supporting information"
          },
          "status": {
            "current" : {
              "state": "%s",
              "timestamp": "2026-05-04T01:02:03.004Z"
            }
          },
          "discussions": {
            "tpdName": "%s",
            "tpdEmail": "%s"
          }
        }
        """.formatted(traineeId, MANAGING_DEANERY, state, TPD_NAME, TPD_EMAIL);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_TPD_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    MimeMessage message = messageCaptor.getValue();
    Document content = Jsoup.parse((String) message.getContent());

    URL resource = getClass().getResource(
        "/email/" + type.getTemplateName() + "-full-email-contacts.html");
    assertThat("Expected email template resource.", resource, notNullValue());
    Document expectedContent = Jsoup.parse(Paths.get(resource.toURI()).toFile());
    assertThat("Unexpected content.", content.html(), is(expectedContent.html()));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      APPROVED  | LTFT_APPROVED_TPD
      SUBMITTED | LTFT_SUBMITTED_TPD
      """)
  void shouldSendTpdNotificationWithExceptionalDetailsWhenLtftIsExceptional(
      String state, NotificationType type) throws Exception {
    when(userAccountService.getUserDetailsById(USER_ID)).thenReturn(
        new UserDetails(true, EMAIL, TITLE, FAMILY_NAME, GIVEN_NAME, GMC));

    when(notificationService.getOwnerContactList(MANAGING_DEANERY, SPECIALTY)).thenReturn(
        EXPECTED_CONTACTS.stream()
            .map(ct -> Map.of(
                "contact", ct + "@example.com",
                "contactTypeName", ct.getContactTypeName()
            ))
            .toList());
    when(notificationService.getOwnerContact(any(), any(), eq(TSS_SUPPORT),
        eq(""))).thenCallRealMethod();
    when(notificationService.getHrefTypeForContact(any())).thenCallRealMethod();

    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "ltft_47165_001",
          "formName": "form_name",
          "personalDetails": {
            "gmcNumber": "1234567"
          },
          "programmeMembership": {
            "name": "General Practice",
            "startDate": "2025-01-03",
            "managingDeanery": "%s",
            "wte": 1.0
          },
          "change": {
            "startDate": "2026-12-03",
            "wte": 0.5
          },
          "reasons": {
            "selected": [
            "Training / career development",
            "other"
            ],
            "otherDetail": "I just need a break from training",
            "supportingInformation": "some supporting information"
          },
          "status": {
            "current" : {
              "state": "%s",
              "timestamp": "2026-05-04T01:02:03.004Z"
            }
          },
          "discussions": {
            "tpdName": "%s",
            "tpdEmail": "%s"
          },
          "exceptionalReasons": {
            "exceptional": %s,
            "supportingInformation": "%s",
            "startDate": "%s"
          }
        }
        """.formatted(traineeId, MANAGING_DEANERY, state, TPD_NAME, TPD_EMAIL,
        EXCEPTIONAL, EXCEPTIONAL_REASON, EXCEPTIONAL_DATE);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_TPD_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    MimeMessage message = messageCaptor.getValue();
    Document content = Jsoup.parse((String) message.getContent());

    URL resource = getClass().getResource(
        "/email/" + type.getTemplateName() + "-exceptional.html");
    assertThat("Expected email template resource.", resource, notNullValue());
    Document expectedContent = Jsoup.parse(Paths.get(resource.toURI()).toFile());
    assertThat("Unexpected content.", content.html(), is(expectedContent.html()));
  }

  @Test
  void shouldSendApprovedTpdNotificationWithExceptionalDetailsWhenLtftExceptionalIsAccepted()
      throws Exception {
    when(userAccountService.getUserDetailsById(USER_ID)).thenReturn(
        new UserDetails(true, EMAIL, TITLE, FAMILY_NAME, GIVEN_NAME, GMC));

    when(notificationService.getOwnerContactList(MANAGING_DEANERY, SPECIALTY)).thenReturn(
        EXPECTED_CONTACTS.stream()
            .map(ct -> Map.of(
                "contact", ct + "@example.com",
                "contactTypeName", ct.getContactTypeName()
            ))
            .toList());
    when(notificationService.getOwnerContact(any(), any(), eq(TSS_SUPPORT),
        eq(""))).thenCallRealMethod();
    when(notificationService.getHrefTypeForContact(any())).thenCallRealMethod();

    // APPROVED with Change Start Date same as Exceptional Date
    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "ltft_47165_001",
          "formName": "form_name",
          "personalDetails": {
            "gmcNumber": "1234567"
          },
          "programmeMembership": {
            "name": "General Practice",
            "startDate": "2025-01-03",
            "managingDeanery": "%s",
            "wte": 1.0
          },
          "change": {
            "startDate": "%s",
            "wte": 0.5
          },
          "reasons": {
            "selected": [
            "Training / career development",
            "other"
            ],
            "otherDetail": "I just need a break from training",
            "supportingInformation": "some supporting information"
          },
          "status": {
            "current" : {
              "state": "APPROVED",
              "timestamp": "2026-05-04T01:02:03.004Z"
            }
          },
          "discussions": {
            "tpdName": "%s",
            "tpdEmail": "%s"
          },
          "exceptionalReasons": {
            "exceptional": %s,
            "supportingInformation": "%s",
            "startDate": "%s"
          }
        }
        """.formatted(traineeId, MANAGING_DEANERY, EXCEPTIONAL_DATE, TPD_NAME, TPD_EMAIL,
        EXCEPTIONAL, EXCEPTIONAL_REASON, EXCEPTIONAL_DATE);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_TPD_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    MimeMessage message = messageCaptor.getValue();
    Document content = Jsoup.parse((String) message.getContent());

    URL resource = getClass().getResource(
        "/email/" + LTFT_APPROVED_TPD.getTemplateName() + "-exceptional-accepted.html");
    assertThat("Expected email template resource.", resource, notNullValue());
    Document expectedContent = Jsoup.parse(Paths.get(resource.toURI()).toFile());
    assertThat("Unexpected content.", content.html(), is(expectedContent.html()));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      APPROVED  | LTFT_APPROVED_TPD  | v1.0.4
      REJECTED  | LTFT_REJECTED_TPD  | v1.0.0
      SUBMITTED | LTFT_SUBMITTED_TPD | v1.0.4
      """)
  void shouldStoreTpdNotificationHistoryWhenMessageSent(String state, NotificationType type,
      String expectedVersion) {
    when(userAccountService.getUserDetailsById(USER_ID)).thenReturn(
        new UserDetails(true, EMAIL, TITLE, FAMILY_NAME, GIVEN_NAME, GMC));

    when(notificationService.getOwnerContactList(MANAGING_DEANERY, SPECIALTY)).thenReturn(
        EXPECTED_CONTACTS.stream()
            .map(ct -> Map.of(
                "contact", "https://test/" + ct,
                "contactTypeName", ct.getContactTypeName()
            ))
            .toList());
    when(notificationService.getOwnerContact(any(), any(), eq(TSS_SUPPORT),
        eq(""))).thenCallRealMethod();
    when(notificationService.getHrefTypeForContact(any())).thenCallRealMethod();

    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "%s",
          "formName": "%s",
          "programmeMembership": {
            "managingDeanery": "%s"
          },
          "discussions": {
            "tpdEmail": "%s"
          },
          "exceptionalReasons": {
            "exceptional": "%s",
            "supportingInformation": "%s",
            "startDate": "%s"
          },
          "status": {
            "current" : {
              "state": "%s",
              "timestamp": "%s"
            }
          }
        }
        """.formatted(traineeId, FORM_REF, LTFT_NAME, MANAGING_DEANERY, TPD_EMAIL, EXCEPTIONAL,
        EXCEPTIONAL_REASON, EXCEPTIONAL_DATE, state, TIMESTAMP);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_TPD_QUEUE, eventJson);

    Criteria criteria = Criteria.where("recipient.id").is(traineeId);
    Query query = Query.query(criteria);
    List<History> histories = new ArrayList<>();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> {
          List<History> found = mongoTemplate.find(query, History.class);
          assertThat("Unexpected history count.", found.size(), is(1));
          histories.addAll(found);
        });

    History history = histories.get(0);
    assertThat("Unexpected notification id.", history.id(), notNullValue());
    assertThat("Unexpected notification type.", history.type(), is(type));
    assertThat("Unexpected sent at.", history.sentAt(), notNullValue());

    RecipientInfo recipient = history.recipient();
    assertThat("Unexpected recipient id.", recipient.id(), is(traineeId));
    assertThat("Unexpected message type.", recipient.type(), is(MessageType.EMAIL));
    assertThat("Unexpected contact.", recipient.contact(), is(TPD_EMAIL));

    TemplateInfo templateInfo = history.template();
    assertThat("Unexpected template name.", templateInfo.name(), is(type.getTemplateName()));
    assertThat("Unexpected template version.", templateInfo.version(), is(expectedVersion));

    Map<String, Object> storedVariables = templateInfo.variables();
    assertThat("Unexpected template variable count.", storedVariables.size(), is(6));
    assertThat("Unexpected template variable.", storedVariables.get("familyName"), is(FAMILY_NAME));
    assertThat("Unexpected template variable.", storedVariables.get("givenName"), is(GIVEN_NAME));

    LtftUpdateEvent event = (LtftUpdateEvent) storedVariables.get("var");
    assertThat("Unexpected trainee ID.", event.getTraineeId(), is(traineeId));
    assertThat("Unexpected form ref.", event.getFormRef(), is(FORM_REF));
    assertThat("Unexpected form name.", event.getFormName(), is(LTFT_NAME));
    assertThat("Unexpected exceptional.",
        event.getExceptionalReasons().exceptional(), is(EXCEPTIONAL));
    assertThat("Unexpected exceptional date.",
        event.getExceptionalReasons().startDate(), is(EXCEPTIONAL_DATE));
    assertThat("Unexpected exceptional reason.",
        event.getExceptionalReasons().supportingInformation(), is(EXCEPTIONAL_REASON));
    assertThat("Unexpected state.", event.getState(), is(state));
    assertThat("Unexpected timestamp.", event.getTimestamp(), is(TIMESTAMP));

    Map<String, Contact> contacts = (Map<String, Contact>) storedVariables.get("contacts");
    assertThat("Unexpected contact count.", contacts.keySet(), hasSize(4));
    EXPECTED_CONTACTS.forEach(ct -> {
      Contact contact = contacts.get(ct.name());
      assertThat("Unexpected contact link.", contact.contact(), is("https://test/" + ct));
      assertThat("Unexpected contact HREF type.", contact.type(), is("url"));
    });
  }

  @Test
  void shouldSendMinimalAssignmentNotificationWhenNoNameProvided() throws Exception {
    String adminEmail = "admin@tis.nhs.uk";
    String eventString = """
        {
          "traineeTisId": "%s",
          "status": {
            "current" : {
              "state": "SUBMITTED",
              "assignedAdmin": {
                "email": "%s"
              }
            }
          }
        }
        """.formatted(traineeId, adminEmail);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_ASSIGNMENT_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    MimeMessage message = messageCaptor.getValue();
    Document content = Jsoup.parse((String) message.getContent());

    URL resource = getClass().getResource("/email/ltft-updated-assignment-minimal.html");
    assertThat("Expected email template resource.", resource, notNullValue());
    Document expectedContent = Jsoup.parse(Paths.get(resource.toURI()).toFile());
    assertThat("Unexpected content.", content.html(), is(expectedContent.html()));
  }

  @Test
  void shouldSendFullAssignmentNotificationWhenNameProvided() throws Exception {
    String adminEmail = "admin@tis.nhs.uk";
    String adminName = "Admin User";
    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "%s",
          "status": {
            "current" : {
              "state": "SUBMITTED",
              "assignedAdmin": {
                "name": "%s",
                "email": "%s",
                "role": "ADMIN"
              }
            }
          }
        }
        """.formatted(traineeId, FORM_REF, adminName, adminEmail);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    sqsTemplate.send(LTFT_UPDATED_ASSIGNMENT_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();

    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    MimeMessage message = messageCaptor.getValue();
    assertThat("Unexpected subject.", message.getSubject(),
        is("LTFT application awaits your review: " + FORM_REF));
    Document content = Jsoup.parse((String) message.getContent());

    URL resource = getClass().getResource(
        "/email/ltft-updated-assignment-full-email-contacts.html");
    assertThat("Expected email template resource.", resource, notNullValue());
    Document expectedContent = Jsoup.parse(Paths.get(resource.toURI()).toFile());
    assertThat("Unexpected content.", content.html(), is(expectedContent.html()));
  }

  @Test
  void shouldSkipAssignmentNotificationWhenCooldownActive() throws Exception {
    String adminEmail = "cooldown-test@tis.nhs.uk";
    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "ltft_form_001",
          "status": {
            "current" : {
              "state": "SUBMITTED",
              "assignedAdmin": {
                "name": "Admin User",
                "email": "%s",
                "role": "ADMIN"
              }
            }
          }
        }
        """.formatted(traineeId, adminEmail);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    // First message — should send email.
    sqsTemplate.send(LTFT_UPDATED_ASSIGNMENT_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();
    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    // Reset mock so we can verify no further sends.
    reset(mailSender);
    when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

    // Second message within cooldown — invoke listener directly to avoid SQS timing issues.
    LtftUpdateEvent secondEvent = JsonMapper.builder().build()
        .readValue(eventString, LtftUpdateEvent.class);
    listener.handleLtftUpdateAssignment(secondEvent);

    // Check history for SKIPPED entry.
    Criteria criteria = Criteria.where("recipient.contact").is(adminEmail)
        .and("status").is(NotificationStatus.SKIPPED);
    Query query = Query.query(criteria);
    List<History> found = mongoTemplate.find(query, History.class);
    assertThat("Expected a SKIPPED history entry.", found, hasSize(1));

    // Verify no additional email was sent.
    verify(mailSender, never()).send(any(MimeMessage.class));
  }

  @Test
  void shouldSendAssignmentNotificationAfterCooldownExpires() throws Exception {
    String adminEmail = "cooldown-expire@tis.nhs.uk";
    String eventString = """
        {
          "traineeTisId": "%s",
          "formRef": "ltft_form_002",
          "status": {
            "current" : {
              "state": "SUBMITTED",
              "assignedAdmin": {
                "name": "Admin User",
                "email": "%s",
                "role": "ADMIN"
              }
            }
          }
        }
        """.formatted(traineeId, adminEmail);

    JsonNode eventJson = JsonMapper.builder()
        .build()
        .readTree(eventString);

    // First message — should send email.
    sqsTemplate.send(LTFT_UPDATED_ASSIGNMENT_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.captor();
    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor.capture()));

    // Wait for the cooldown key to expire in Redis (verifies real TTL behaviour).
    String cooldownKey = LtftService.ASSIGNMENT_COOLDOWN_KEY_PREFIX + adminEmail;
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> Boolean.FALSE.equals(redisTemplate.hasKey(cooldownKey)));

    // Reset mock to verify the next send independently.
    reset(mailSender);
    when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

    // Third message after cooldown expires — should send email again.
    sqsTemplate.send(LTFT_UPDATED_ASSIGNMENT_QUEUE, eventJson);

    ArgumentCaptor<MimeMessage> messageCaptor2 = ArgumentCaptor.captor();
    await()
        .pollInterval(Duration.ofSeconds(2))
        .atMost(Duration.ofSeconds(10))
        .ignoreExceptions()
        .untilAsserted(() -> verify(mailSender).send(messageCaptor2.capture()));

    // Verify email was sent after cooldown expired.
    assertThat("Expected email to be sent after cooldown.",
        messageCaptor2.getValue(), notNullValue());
  }
}
