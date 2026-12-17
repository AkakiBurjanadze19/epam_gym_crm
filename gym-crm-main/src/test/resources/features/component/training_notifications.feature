Feature: Training management notifies the trainer workload service
  Every training that is created or deleted is written to the database together with an outbox event. After
  the commit the event is published to "trainer.workload.queue" as an ADD or DELETE notification for the
  trainer workload service. A rejected request publishes nothing.

  Background:
    Given a trainer "Jane Smith" specialised in "Strength Training" is registered and active
    And a trainee "John Doe" is registered
    And "John Doe" has assigned the trainer "Jane Smith"

  Scenario: Creating a training publishes an ADD notification
    When "John Doe" creates a training "Morning Strength" with "Jane Smith" on 2024-01-15 for 60 minutes
    Then the response status is 200
    And an "ADD" notification for trainer "Jane Smith" is published with date 2024-01-15 and 60 minutes
    And the notification names the trainer "Jane Smith" with status active
    And the notification carries the transaction ID of the response

  Scenario: The trainer can also book a training with an assigned trainee
    When "Jane Smith" creates a training "Evening Strength" with "Jane Smith" for "John Doe" on 2024-02-01 for 45 minutes
    Then the response status is 200
    And an "ADD" notification for trainer "Jane Smith" is published with date 2024-02-01 and 45 minutes

  Scenario: Deleting a training publishes a DELETE notification for the same training
    Given "John Doe" has created a training with "Jane Smith" on 2024-02-10 for 45 minutes
    When "Jane Smith" deletes that training
    Then the response status is 200
    And a "DELETE" notification for trainer "Jane Smith" is published with date 2024-02-10 and 45 minutes
    And the DELETE notification refers to the same training as the ADD notification

  Scenario: Deleting a trainee publishes a DELETE notification for each of its trainings
    Given "John Doe" has created a training with "Jane Smith" on 2024-03-01 for 30 minutes
    And "John Doe" has created a training with "Jane Smith" on 2024-03-02 for 40 minutes
    When "John Doe" deletes the trainee profile
    Then the response status is 200
    And 2 "DELETE" notifications for trainer "Jane Smith" are published

  Scenario: A trainer who is not assigned to the trainee can't be booked
    Given a trainer "Max Payne" specialised in "Stretching" is registered and active
    When "John Doe" creates a training "Stretch" with "Max Payne" on 2024-01-15 for 60 minutes
    Then the response status is 400
    And the error message says that "Max Payne" is not assigned to "John Doe"
    And no workload notification is published

  Scenario Outline: A training with invalid data is rejected without a notification
    When "John Doe" creates a training "<name>" with "Jane Smith" on <date> for <minutes> minutes
    Then the response status is 400
    And the error details mention the field "<field>"
    And no workload notification is published

    Examples:
      | name    | date       | minutes | field            |
      | Morning | 2024-01-15 | 0       | trainingDuration |
      | Morning | 2024-01-15 | 601     | trainingDuration |
      | Morning | 1999-12-31 | 60      | trainingDate     |
      |         | 2024-01-15 | 60      | trainingName     |

  Scenario: Another trainee can't book a training for John Doe
    Given a trainee "Eve Adams" is registered
    When "Eve Adams" creates a training "Intruder" with "Jane Smith" for "John Doe" on 2024-01-15 for 60 minutes
    Then the response status is 403
    And no workload notification is published

  Scenario: Creating a training needs an access token
    When a training is created without an access token
    Then the response status is 401
    And no workload notification is published
