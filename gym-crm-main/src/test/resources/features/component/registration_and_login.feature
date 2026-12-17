Feature: Registration and login
  Trainees and trainers register without credentials and receive a generated username and password.
  With them they log in and get a JWT access token for the protected API.

  Scenario: A trainee registers and logs in with the generated password
    When a trainee registers as "Anna Lee"
    Then the response status is 201
    And the response contains the generated username of "Anna Lee" and a 10 character password
    When "Anna Lee" logs in with the generated password
    Then the response status is 200
    And the response contains a bearer access token for a "TRAINEE"

  Scenario: A trainer registers with a specialization and logs in
    When a trainer registers as "Mark Twain" specialised in "Stretching"
    Then the response status is 201
    When "Mark Twain" logs in with the generated password
    Then the response status is 200
    And the response contains a bearer access token for a "TRAINER"

  Scenario Outline: Trainer registration with invalid data is rejected
    When a trainer registers with first name "<first name>", last name "<last name>" and specialization "<specialization>"
    Then the response status is 400
    And the error message is "<message>"

    Examples:
      | first name | last name | specialization    | message                      |
      |            | Twain     | Stretching        | Invalid input data           |
      | Mark       |           | Stretching        | Invalid input data           |
      | Mark       | Twain     | Yoga              | Invalid specialization: Yoga |

  Scenario: The same trainee can't register twice
    Given a trainee "Chris Evans" is registered
    When "Chris Evans" registers as a trainee again
    Then the response status is 409
    And the error message is "User with this name already exists as a trainee"

  Scenario: A trainer with the name of an existing trainee gets a username of their own
    Given a trainee "Chris Evans" is registered
    When a trainer registers with the same name as trainee "Chris Evans", specialised in "Stretching"
    Then the response status is 201
    And the generated username differs from the username of "Chris Evans"

  Scenario: A wrong password is rejected
    Given a trainee "Olga Ivanova" is registered
    When "Olga Ivanova" logs in with the password "wrong-password"
    Then the response status is 400
    And the error message is "Invalid username or password"

  Scenario: Three wrong passwords lock the login, even for the right password
    Given a trainee "Olga Ivanova" is registered
    When "Olga Ivanova" logs in with the password "wrong-password" 3 times
    And "Olga Ivanova" logs in with the generated password
    Then the response status is 429
    And the response has a "Retry-After" header
    And the error message is "Too many failed attempts. Try again later."

  Scenario: The protected API needs an access token
    When a profile is requested without an access token
    Then the response status is 401
