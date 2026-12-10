/*
 * The MIT License (MIT)
 *
 * Copyright 2026 Crown Copyright (Health Education England)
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

package uk.nhs.tis.trainee.notifications.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.mongodb.core.annotation.Collation;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import uk.nhs.tis.trainee.notifications.model.UserAccount;

/**
 * A repository of user accounts.
 */
@Repository
public interface UserAccountRepository extends MongoRepository<UserAccount, UUID> {

  /** Case-insensitive collation, must match the collation of the email index. */
  String EMAIL_COLLATION = "{ 'locale': 'en', 'strength': 2 }";

  /**
   * Find all user accounts linked to the given trainee.
   *
   * @param traineeId The TIS ID of the trainee.
   * @return The found user accounts, empty if none found.
   */
  List<UserAccount> findAllByTraineeId(String traineeId);

  /**
   * Find the most recently modified account with the given Cognito subject.
   *
   * @param sub The Cognito subject of the account.
   * @return The found account, empty if none found.
   */
  Optional<UserAccount> findFirstBySubOrderByLastModifiedDesc(String sub);

  /**
   * Find the most recently modified account with the given email, ignoring case.
   *
   * @param email The email of the account.
   * @return The found account, empty if none found.
   */
  @Collation(EMAIL_COLLATION)
  Optional<UserAccount> findFirstByEmailOrderByLastModifiedDesc(String email);
}
