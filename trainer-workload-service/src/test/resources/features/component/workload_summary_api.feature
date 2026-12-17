Feature: Trainer workload summary API
  Other microservices (the main app) read a trainer's workload over REST. Every endpoint is internal:
  it needs a short-lived service token whose audience is the workload service.

  Background:
    Given the main app reported these trainings of trainer "Jane.Smith":
      | training | action | date       | minutes |
      | 101      | ADD    | 2024-01-15 | 60      |
      | 102      | ADD    | 2024-01-20 | 30      |
      | 103      | ADD    | 2025-02-03 | 45      |

  Scenario: A service reads the summary of all years
    When a service requests the workload summary of "Jane.Smith"
    Then the response status is 200
    And the summary belongs to "Jane" "Smith" with status active
    And the summary contains:
      | year | month | minutes |
      | 2024 | 1     | 90      |
      | 2025 | 2     | 45      |

  Scenario: A service reads the summary grouped by year
    When a service requests the yearly workload summary of "Jane.Smith"
    Then the response status is 200
    And the summary contains:
      | year | month | minutes |
      | 2024 | 1     | 90      |
      | 2025 | 2     | 45      |

  Scenario: A service reads a single year
    When a service requests the workload summary of "Jane.Smith" for the year "2025"
    Then the response status is 200
    And the summary contains:
      | year | month | minutes |
      | 2025 | 2     | 45      |

  Scenario: A year without trainings is returned empty
    When a service requests the workload summary of "Jane.Smith" for the year "2023"
    Then the response status is 200
    And the summary has the year 2023 without months

  Scenario: An unknown trainer has an empty summary
    When a service requests the workload summary of "Nobody.Here"
    Then the response status is 200
    And the summary has no trainer details and no training minutes

  Scenario: A year that is not four digits is not found
    When a service requests the workload summary of "Jane.Smith" for the year "24"
    Then the response status is 404

  Scenario Outline: A caller without a valid service token is rejected
    When the workload summary of "Jane.Smith" is requested with <credentials>
    Then the response status is 401
    And the response header "WWW-Authenticate" is "Bearer"
    And the error message is "A valid service token is required"

    Examples:
      | credentials                           |
      | "no token"                            |
      | "a trainer's access token"            |
      | "an expired service token"            |
      | "a service token for another service" |
      | "a token signed with another secret"  |

  Scenario: Workload updates are not accepted over HTTP
    When a service posts a workload update for "Jane.Smith" over HTTP
    Then the response status is 404
    And the workload of trainer "Jane.Smith" is:
      | year | month | minutes |
      | 2024 | 1     | 90      |
      | 2025 | 2     | 45      |
