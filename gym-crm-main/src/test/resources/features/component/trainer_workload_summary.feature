Feature: A trainer reads the own workload summary through the main app
  The main app forwards the request to the trainer workload service (found through service discovery) with a
  short-lived service token and returns its answer. The workload service is replaced by a stub here.

  Background:
    Given a trainer "Jane Smith" specialised in "Strength Training" is registered and active
    And the workload service has this summary for trainer "Jane Smith":
      | year | month | minutes |
      | 2024 | 1     | 90      |
      | 2024 | 3     | 45      |

  Scenario: The trainer gets the summary from the workload service
    When "Jane Smith" requests the own workload summary
    Then the response status is 200
    And the workload summary contains:
      | year | month | minutes |
      | 2024 | 1     | 90      |
      | 2024 | 3     | 45      |
    And the workload service was asked for the summary of "Jane Smith"
    And the workload service request carried a service token for "trainer-workload-service"
    And the workload service request carried the transaction ID of the response

  Scenario: The year filter is passed on to the workload service
    When "Jane Smith" requests the own workload summary for 2024
    Then the response status is 200
    And the workload service was asked for the 2024 summary of "Jane Smith"

  Scenario Outline: A failing workload service makes the summary unavailable
    Given the workload service <failure>
    When "Jane Smith" requests the own workload summary
    Then the response status is 503
    And the error message is "Trainer workload service is unavailable, try again later"

    Examples:
      | failure                      |
      | answers with status 500      |
      | answers with status 401      |
      | drops the connection         |

  Scenario: A trainer can't read another trainer's summary
    Given a trainer "Max Payne" specialised in "Stretching" is registered and active
    When "Max Payne" requests the workload summary of "Jane Smith"
    Then the response status is 403
    And the workload service was not called

  Scenario: A trainee can't read a trainer's summary
    Given a trainee "John Doe" is registered
    When "John Doe" requests the workload summary of "Jane Smith"
    Then the response status is 403
    And the workload service was not called

  Scenario: A year that is not a number is rejected before calling the workload service
    When "Jane Smith" requests the own workload summary for "last-year"
    Then the response status is 400
    And the workload service was not called
