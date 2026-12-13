# Repository Guidelines

## Project Structure

Keep service entry points and the directory layout in the root `README.md`. Phase 1 has Java core, Python AI and TypeScript web applications. Create directories as files need them so the documented layout matches the checkout.

## Local Development and Testing

For each runnable contribution, document the required runtime version and the exact commands to install dependencies, run the program, and execute its tests. Verify those commands from the repository root.

When adding behavior, include a test that demonstrates the expected result. For a bug fix, include a case that fails before the fix and passes afterward. Use the selected framework’s test discovery and file naming conventions. There is currently no coverage threshold.

## Coding Style

Follow the existing conventions in each service. When introducing a language, follow its standard naming and formatting conventions. If the contribution adds a formatter, commit its configuration and document how to run it so other contributors can reproduce the formatting.

## Commits and Pull Requests

This directory has no Git history or pull request template. Once version control is initialized, use short, imperative commit subjects such as `Add project entry point`. In a pull request, explain the change, list the verification commands you ran, and link a related issue when one exists.

## Phase handoff documentation

For each feature, fix or configuration change, update the owning guide linked from [the phase index](docs/PHASES.md) in the same change. Explain the user-visible effect, request flow, affected files, service and database ownership, Docker and third-party setup, and the reason for each change where applicable. Keep the folder-by-folder file map current. Append the tests run, commands, observed results and open blockers. Mark planned work and unverified integrations explicitly. At each checkpoint refresh the index status and link the guide in the handoff.
