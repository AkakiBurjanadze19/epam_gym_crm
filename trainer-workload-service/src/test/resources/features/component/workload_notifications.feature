Feature: Trainer workload is kept up to date from ActiveMQ notifications
  The main application publishes an ADD or DELETE notification to "trainer.workload.queue" for every
  training it creates or deletes. The workload service keeps one summary document per trainer in MongoDB
  with the training minutes per year and month, and remembers which trainings it has already applied.

  Scenario: The first training of a trainer creates the trainer's summary document
    When the main app reports that training 101 of trainer "Jane.Smith" was added on 2024-01-15 for 60 minutes
    Then trainer "Jane.Smith" has a summary document for "Jane" "Smith" with status active
    And the workload of trainer "Jane.Smith" is:
      | year | month | minutes |
      | 2024 | 1     | 60      |
    And training 101 is recorded as "ADD" for trainer "Jane.Smith"

  Scenario: Trainings of the same month add up while other months and years are kept apart
    When the main app reports these trainings of trainer "Jane.Smith":
      | training | action | date       | minutes |
      | 101      | ADD    | 2024-01-15 | 60      |
      | 102      | ADD    | 2024-01-20 | 30      |
      | 103      | ADD    | 2024-03-10 | 45      |
      | 104      | ADD    | 2025-01-05 | 20      |
    Then the workload of trainer "Jane.Smith" is:
      | year | month | minutes |
      | 2024 | 1     | 90      |
      | 2024 | 3     | 45      |
      | 2025 | 1     | 20      |

  Scenario: Deleting a training subtracts its minutes and drops a month that reaches zero
    Given the main app reported these trainings of trainer "Jane.Smith":
      | training | action | date       | minutes |
      | 101      | ADD    | 2024-01-15 | 60      |
      | 102      | ADD    | 2024-03-10 | 45      |
    When the main app reports that training 102 of trainer "Jane.Smith" was deleted on 2024-03-10 for 45 minutes
    Then the workload of trainer "Jane.Smith" is:
      | year | month | minutes |
      | 2024 | 1     | 60      |
    And training 102 is recorded as "DELETE" for trainer "Jane.Smith"

  Scenario: The trainer's name and status follow the latest notification
    Given the main app reported that training 101 of trainer "Jane.Smith" was added on 2024-01-15 for 60 minutes
    When the main app reports that training 102 of trainer "Jane.Smith" was added on 2024-01-16 for 30 minutes, with the trainer named "Janet" "Smithson" and inactive
    Then trainer "Jane.Smith" has a summary document for "Janet" "Smithson" with status inactive
    And the workload of trainer "Jane.Smith" is:
      | year | month | minutes |
      | 2024 | 1     | 90      |

  Scenario: A redelivered ADD notification is counted only once
    When the main app reports that training 101 of trainer "Jane.Smith" was added on 2024-01-15 for 60 minutes
    And the same notification is delivered again
    Then the workload of trainer "Jane.Smith" is:
      | year | month | minutes |
      | 2024 | 1     | 60      |

  Scenario: A redelivered DELETE notification is applied only once
    Given the main app reported these trainings of trainer "Jane.Smith":
      | training | action | date       | minutes |
      | 101      | ADD    | 2024-01-15 | 60      |
      | 102      | ADD    | 2024-01-20 | 30      |
    When the main app reports that training 101 of trainer "Jane.Smith" was deleted on 2024-01-15 for 60 minutes
    And the same notification is delivered again
    Then the workload of trainer "Jane.Smith" is:
      | year | month | minutes |
      | 2024 | 1     | 30      |

  Scenario: A DELETE that overtakes its ADD cancels the training
    When the main app reports that training 201 of trainer "Jane.Smith" was deleted on 2024-02-01 for 50 minutes
    And the main app reports that training 201 of trainer "Jane.Smith" was added on 2024-02-01 for 50 minutes
    Then trainer "Jane.Smith" has no training minutes
    And training 201 is recorded as "DELETE" for trainer "Jane.Smith"

  Scenario Outline: An invalid notification goes to the dead letter queue and changes nothing
    When a notification with <problem> arrives on the workload queue
    Then the notification is moved to the dead letter queue with reason "<reason>" and its original body
    And there is no summary document for trainer "Bad.Message"

    Examples:
      | problem                         | reason            |
      | "malformed JSON"                | MALFORMED_JSON    |
      | "an unknown action"             | MALFORMED_JSON    |
      | "a blank trainer username"      | VALIDATION_FAILED |
      | "a negative duration"           | VALIDATION_FAILED |
      | "a missing training date"       | VALIDATION_FAILED |
      | "the message type of another producer" | UNKNOWN_TYPE |

  Scenario: An invalid notification does not hold up the valid ones behind it
    When a notification with "malformed JSON" arrives on the workload queue
    And the main app reports that training 101 of trainer "Jane.Smith" was added on 2024-01-15 for 60 minutes
    Then the workload of trainer "Jane.Smith" is:
      | year | month | minutes |
      | 2024 | 1     | 60      |
    And the notification is moved to the dead letter queue with reason "MALFORMED_JSON" and its original body
