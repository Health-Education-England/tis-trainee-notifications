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

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import uk.nhs.tis.trainee.notifications.dto.UserDetails;
import uk.nhs.tis.trainee.notifications.model.UserAccount;
import uk.nhs.tis.trainee.notifications.repository.UserAccountRepository;

/**
 * A service providing user account data from the database. A trainee without a stored account is
 * considered not registered.
 */
@Slf4j
@Service
public class UserAccountService {

  private final UserAccountRepository repository;

  UserAccountService(UserAccountRepository repository) {
    this.repository = repository;
  }

  /**
   * Get all user account IDs associated with the given person ID.
   *
   * @param personId The person ID to get the user IDs for.
   * @return The found user IDs, or empty if not found.
   */
  public Set<String> getUserAccountIds(String personId) {
    return repository.findAllByTraineeId(personId).stream()
        .map(UserAccount::sub)
        .filter(Objects::nonNull)
        .collect(Collectors.toSet());
  }

  /**
   * Get the user account details for a given user email, ignoring case.
   *
   * @param email The user email to get the account details for.
   * @return The found user account details.
   * @throws IllegalArgumentException if there is no matching account.
   */
  public UserDetails getUserDetailsByEmail(String email) {
    log.info("Getting user details for account email {}", email);
    return repository.findFirstByEmailIgnoreCaseOrderByLastModifiedDesc(email)
        .map(this::toUserDetails)
        .orElseThrow(() -> new IllegalArgumentException("No matching user exists."));
  }

  /**
   * Get the user account details for a given user ID.
   *
   * @param userAccountId The user ID to get the details of.
   * @return The found user account details.
   * @throws IllegalArgumentException if there is no matching account.
   */
  public UserDetails getUserDetailsById(String userAccountId) {
    log.info("Getting user details for account ID {}", userAccountId);
    return repository.findFirstBySubOrderByLastModifiedDesc(userAccountId)
        .map(this::toUserDetails)
        .orElseThrow(() -> new IllegalArgumentException("No matching user exists."));
  }

  /**
   * Convert a stored user account to user details.
   *
   * @param account The stored account.
   * @return The user details.
   */
  private UserDetails toUserDetails(UserAccount account) {
    return new UserDetails(true, account.email(), null, account.surname(), account.forename(),
        null);
  }
}
