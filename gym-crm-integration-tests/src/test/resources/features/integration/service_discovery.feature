Feature: The microservices run side by side and find each other through Eureka
  The main app, the trainer workload service and the Eureka server run as separate processes. Both services
  register with Eureka, whose registry is protected with HTTP Basic credentials.

  Scenario Outline: Every service reports itself healthy
    Then the health of "<service>" is "UP"

    Examples:
      | service                  |
      | gym-crm-eureka-server    |
      | trainer-workload-service |
      | gym-crm-main             |

  Scenario: Both microservices are registered in Eureka
    When the Eureka registry is read with the Eureka credentials
    Then the response status is 200
    And the registry eventually lists "GYM-CRM-MAIN" as UP
    And the registry eventually lists "TRAINER-WORKLOAD-SERVICE" as UP

  Scenario: The registry can't be read without credentials
    When the Eureka registry is read without credentials
    Then the response status is 401

  Scenario: The registry can't be read with wrong credentials
    When the Eureka registry is read with the password "not-the-password"
    Then the response status is 401
