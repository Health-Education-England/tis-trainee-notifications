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
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.nhs.tis.trainee.notifications.dto.UserDetails;
import uk.nhs.tis.trainee.notifications.model.UserAccount;
import uk.nhs.tis.trainee.notifications.repository.UserAccountRepository;

class UserAccountServiceTest {

  private static final String SUB = UUID.randomUUID().toString();
  private static final String PERSON_ID = "40";
  private static final String EMAIL = "anthony.gilliam@tis.nhs.uk";
  private static final String FAMILY_NAME = "Gilliam";
  private static final String GIVEN_NAME = "Anthony";

  private UserAccountService service;
  private UserAccountRepository repository;

  @BeforeEach
  void setUp() {
    repository = mock(UserAccountRepository.class);
    service = new UserAccountService(repository);
  }

  @Test
  void shouldReturnEmptyIdsWhenNoAccountsForPerson() {
    when(repository.findAllByTraineeId(PERSON_ID)).thenReturn(List.of());

    assertThat("Unexpected IDs.", service.getUserAccountIds(PERSON_ID), is(Set.of()));
  }

  @Test
  void shouldReturnDistinctNonNullSubsForPerson() {
    when(repository.findAllByTraineeId(PERSON_ID)).thenReturn(
        List.of(account(SUB), account(SUB), account("other-sub"), account(null)));

    assertThat("Unexpected IDs.", service.getUserAccountIds(PERSON_ID),
        is(Set.of(SUB, "other-sub")));
  }

  @Test
  void shouldGetUserDetailsByEmail() {
    when(repository.findFirstByEmailIgnoreCaseOrderByLastModifiedDesc(EMAIL))
        .thenReturn(Optional.of(account(SUB)));

    assertUserDetails(service.getUserDetailsByEmail(EMAIL));
  }

  @Test
  void shouldThrowWhenNoAccountForEmail() {
    when(repository.findFirstByEmailIgnoreCaseOrderByLastModifiedDesc(EMAIL))
        .thenReturn(Optional.empty());

    assertThrows(IllegalArgumentException.class, () -> service.getUserDetailsByEmail(EMAIL));
  }

  @Test
  void shouldGetUserDetailsById() {
    when(repository.findFirstBySubOrderByLastModifiedDesc(SUB))
        .thenReturn(Optional.of(account(SUB)));

    assertUserDetails(service.getUserDetailsById(SUB));
  }

  @Test
  void shouldThrowWhenNoAccountForId() {
    when(repository.findFirstBySubOrderByLastModifiedDesc(SUB)).thenReturn(Optional.empty());

    assertThrows(IllegalArgumentException.class, () -> service.getUserDetailsById(SUB));
  }

  private UserAccount account(String sub) {
    return new UserAccount(UUID.randomUUID(), sub, EMAIL, PERSON_ID, GIVEN_NAME, FAMILY_NAME,
        null);
  }

  private void assertUserDetails(UserDetails details) {
    assertThat("Unexpected registration.", details.isRegistered(), is(true));
    assertThat("Unexpected email.", details.email(), is(EMAIL));
    assertThat("Unexpected family name.", details.familyName(), is(FAMILY_NAME));
    assertThat("Unexpected given name.", details.givenName(), is(GIVEN_NAME));
    assertThat("Unexpected title.", details.title(), nullValue());
    assertThat("Unexpected GMC number.", details.gmcNumber(), nullValue());
  }
}
