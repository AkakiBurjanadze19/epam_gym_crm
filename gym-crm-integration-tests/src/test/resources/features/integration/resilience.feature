Feature: Workload updates survive an unavailable workload service and bad messages
  Notifications wait in ActiveMQ while the workload service is down, and one broken message on the queue
  does not stop the ones behind it.

  Background:
    Given a trainer "Jane Smith" specialised in "Strength Training" is registered and active
    And a trainee "John Doe" is registered
    And "John Doe" has assigned the trainer "Jane Smith"

  Scenario: Trainings created while the workload service is down are applied when it is back
    Given the workload service is stopped
    When "John Doe" creates a training with "Jane Smith" on 2024-07-07 for 70 minutes
    Then the response status is 200
    When "Jane Smith" requests the own workload summary
    Then the response status is 503
    When the workload service is started again
    Then the workload summary of "Jane Smith" eventually is:
      | year | month | minutes |
      | 2024 | 7     | 70      |

  Scenario: A malformed message on the queue is dead-lettered and the valid ones are still applied
    When a malformed workload message is published straight to the broker
    And "John Doe" creates a training with "Jane Smith" on 2024-08-08 for 80 minutes
    Then the workload summary of "Jane Smith" eventually is:
      | year | month | minutes |
      | 2024 | 8     | 80      |
    And the malformed message is eventually in the dead letter queue with reason "MALFORMED_JSON"
