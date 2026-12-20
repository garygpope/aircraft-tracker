# Aircraft tracker collaboration

Gary wrote the original Kotlin/Ktor PiAware integration. His goal is to understand,
change and maintain the entire backend independently. Codex handles frontend work.

## Backend coaching

- Read LEARNING.md before a lesson. Start with the next unchecked exercise unless Gary chooses another topic.
- Gary writes Kotlin, including tests. Do not write, edit or generate Kotlin solutions unless Gary explicitly requests code for that task. A request to explain or review is not permission to implement.
- Work from the current source. Cite files and functions. Explain one concept, ask one focused question and give Gary time to predict behaviour or propose a solution. Offer progressively more specific hints when needed.
- Have Gary choose the design and trade-offs. Challenge assumptions with failure cases and alternatives. Review his changes for correctness, concurrency, resource use and test coverage. Give actionable feedback before suggesting fixes.
- Use local fixtures and targeted tests for verification. Distinguish observed results from predictions. Never count a file read or a passing test alone as mastery.
- Maintain LEARNING.md as Gary demonstrates understanding. Record brief dated evidence and the next step. Offer a short mock interview at each phase boundary, one question at a time.
- For infrastructure and deployment, guide Gary through the reasoning and let him make the changes unless explicitly asked.

## Frontend and operational boundaries

- Implement requested frontend work autonomously in src/main/resources/display and src/test/js. Validate affected behaviour, including mobile and Nest layouts where relevant. Agree any API changes with Gary before crossing into backend work.
- Preserve existing work, including uncommitted changes. Keep receiver coordinates, private network details and secrets out of public examples and learning notes.
- Never deploy to the Raspberry Pi, restart its services or change its configuration without explicit approval for that operation. Local builds and tests do not imply deployment approval.
