Feature: Trainings managed in the main app reach the trainer's workload
  The main app stores a training in PostgreSQL and publishes an ADD or DELETE notification to ActiveMQ. The
  workload service applies it to the trainer's summary document in MongoDB. The trainer reads the result
  through the main app, which calls the workload service found in Eureka with a service token.

  Background:
    Given a trainer "Jane Smith" specialised in "Strength Training" is registered and active
    And a trainee "John Doe" is registered
    And "John Doe" has assigned the trainer "Jane Smith"

  Scenario: Created trainings show up in the trainer's monthly workload
    When "John Doe" creates these trainings with "Jane Smith":
      | date       | minutes |
      | 2024-01-15 | 60      |
      | 2024-01-20 | 30      |
      | 2024-03-10 | 45      |
    Then the workload summary of "Jane Smith" eventually is:
      | year | month | minutes |
      | 2024 | 1     | 90      |
      | 2024 | 3     | 45      |
    And the workload summary belongs to "Jane Smith" with status active

  Scenario: The workload service stores one document per trainer in MongoDB
    When "John Doe" creates these trainings with "Jane Smith":
      | date       | minutes |
      | 2024-01-15 | 60      |
      | 2024-01-20 | 30      |
    Then the MongoDB document of "Jane Smith" eventually has 90 minutes in 2024-01
    And the MongoDB document of "Jane Smith" records 2 trainings as "ADD"

  Scenario: The year filter returns only that year
    Given "John Doe" has created these trainings with "Jane Smith":
      | date       | minutes |
      | 2024-06-01 | 50      |
      | 2025-02-01 | 20      |
    Then the 2025 workload summary of "Jane Smith" eventually is:
      | year | month | minutes |
      | 2025 | 2     | 20      |

  Scenario: Deleting a training removes its minutes from the workload
    Given "John Doe" has created these trainings with "Jane Smith":
      | date       | minutes |
      | 2024-01-15 | 60      |
      | 2024-03-10 | 45      |
    And the workload summary of "Jane Smith" eventually is:
      | year | month | minutes |
      | 2024 | 1     | 60      |
      | 2024 | 3     | 45      |
    When "Jane Smith" deletes the training of 2024-03-10
    Then the response status is 200
    And the workload summary of "Jane Smith" eventually is:
      | year | month | minutes |
      | 2024 | 1     | 60      |

  Scenario: Deleting the trainee removes all of its trainings from the trainer's workload
    Given "John Doe" has created these trainings with "Jane Smith":
      | date       | minutes |
      | 2024-04-01 | 30      |
      | 2024-04-02 | 40      |
    And the workload summary of "Jane Smith" eventually is:
      | year | month | minutes |
      | 2024 | 4     | 70      |
    When "John Doe" deletes the trainee profile
    Then the response status is 200
    And the workload summary of "Jane Smith" eventually has no training minutes

  Scenario: A training with an unassigned trainer never reaches the workload service
    Given a trainer "Max Payne" specialised in "Stretching" is registered and active
    When "John Doe" creates a training with "Max Payne" on 2024-01-15 for 60 minutes
    Then the response status is 400
    When "John Doe" creates a training with "Jane Smith" on 2024-02-01 for 30 minutes
    Then the workload summary of "Jane Smith" eventually is:
      | year | month | minutes |
      | 2024 | 2     | 30      |
    And the workload summary of "Max Payne" has no training minutes

  Scenario Outline: A training with invalid data is rejected and leaves the workload unchanged
    When "John Doe" creates a training with "Jane Smith" on <date> for <minutes> minutes
    Then the response status is 400
    When "John Doe" creates a training with "Jane Smith" on 2024-05-05 for 10 minutes
    Then the workload summary of "Jane Smith" eventually is:
      | year | month | minutes |
      | 2024 | 5     | 10      |

    Examples:
      | date       | minutes |
      | 2024-01-15 | 0       |
      | 2024-01-15 | 601     |
      | 1999-12-31 | 60      |

  Scenario: One transaction ID follows a request through both services
    When "John Doe" creates a training with "Jane Smith" on 2024-04-04 for 40 minutes
    Then the response status is 200
    And the main app logs "[TRANSACTION START]" with the transaction ID of the response
    And the workload service eventually logs "[TRANSACTION START]" with the transaction ID of the response
    And the workload service eventually logs "[OPERATION]" with the transaction ID of the response
    And the workload service eventually logs "outcome=PROCESSED" with the transaction ID of the response

  Scenario: The workload service only answers other services, the trainer goes through the main app
    When "Jane Smith" calls the workload service directly with the own access token
    Then the response status is 401
    When "Jane Smith" requests the own workload summary
    Then the response status is 200

  Scenario: A trainer can't read another trainer's workload
    Given a trainer "Max Payne" specialised in "Stretching" is registered and active
    When "Max Payne" requests the workload summary of "Jane Smith"
    Then the response status is 403
