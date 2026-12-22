
# CrewMate - Project Instructions

## Project Overview
CrewMate is an AI-powered creator workspace that helps content creators manage their complete content workflow:
Brand Brain → Ideas → Hooks → Scripts → Repurposing → Content Library → Calendar → Tasks → Analytics → Performance Insights.

The goal is to build a reliable, user-friendly product that helps creators plan, produce, manage, and improve their content.

## Current Development Focus
- Focus on backend development first.
- The frontend is located in the `frontend/` directory. See `frontend/README.md` for its structure and conventions.
- Implement backend features incrementally and verify each feature before moving forward.
- Do not generate the entire application at once.

## Technology Stack

### Backend
- Java 21
- Spring Boot
- Spring Web MVC
- Spring Data JPA / Hibernate
- Spring Security
- Bean Validation
- Maven
- MySQL
- Lombok

### Planned Technologies
- Spring AI with Gemini
- Redis
- Apache Kafka
- Spring Cloud Gateway
- Eureka Discovery Server
- Spring Cloud Config
- Docker and Docker Compose

Only introduce planned technologies when they are needed for the current task.

## Architecture Guidelines
- Keep the code modular and maintainable.
- Use clear separation between controllers, services, repositories, entities, DTOs, and configuration.
- Keep business logic out of controllers.
- Use DTOs for API requests and responses.
- Use validation for incoming request data.
- Use appropriate HTTP status codes.
- Avoid unnecessary microservices and infrastructure during early development.
- Prefer simple solutions that can evolve as the project grows.

## Coding Guidelines
- Use descriptive class, method, and variable names.
- Follow standard Java naming conventions.
- Prefer constructor-based dependency injection.
- Avoid duplicated business logic.
- Handle errors consistently.
- Add tests for important business logic.
- Do not add dependencies unless they are needed.
- Explain significant architectural decisions.

## Security Guidelines
- Never hardcode passwords, API keys, JWT secrets, or OAuth credentials.
- Use environment variables for secrets.
- Never commit `.env` files or credentials.
- Use BCrypt for password hashing.
- Protect endpoints using Spring Security.
- Validate and sanitize user input.
- Do not expose sensitive information in API responses or logs.
- Never perform external publishing actions without explicit user approval.

## AI Development Rules
- Before making changes, inspect the relevant existing files.
- Make small, focused changes.
- Do not overwrite existing files without checking their contents.
- Explain which files are being created or modified and why.
- Review generated code for correctness, security, and maintainability.
- Run relevant tests or build checks after changes.
- If a requirement is unclear, ask before making a major architectural decision.

## Git Guidelines
- Use meaningful commit messages.
- Keep commits focused on one logical change.
- Do not commit build output, IDE files, system files, or secrets.
- Review `git status` before committing.

## Current Backend Structure
The Spring Boot backend currently lives at the project root.

The React frontend lives in:
`frontend/`

The backend main application class is:
`src/main/java/com/crewmate/crewmate/CrewMateApplication.java`

The project uses MySQL.

## Development Workflow
1. Understand the requirement.
2. Inspect the existing code.
3. Plan the smallest reasonable implementation.
4. Implement the change.
5. Test and review it.
6. Explain the result and any next steps.

Build CrewMate incrementally, with correctness and security taking priority over speed.
