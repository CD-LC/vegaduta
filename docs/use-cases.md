# Ready-to-run use cases

Five packs you can install from `/use-cases` in the console, or with `POST /api/use-cases/{id}/install`.
Installing creates the agents, any sample documents and an active workflow in your workspace. Installing
twice returns the workflow you already have. All sample data is fictional.

| Pack | What happens | Where it stops for a person |
|---|---|---|
| `support-resolution` | Searches a sample help centre and drafts a reply | When the help centre does not cover the ticket, or the ticket is serious |
| `lead-qualification` | Scores a lead and drafts an email for good fits | Every draft |
| `invoice-approval` | Extracts fields, checks totals and a sample purchase-order list | Every invoice |
| `incident-triage` | Searches sample runbooks, proposes severity, cause and next action | Every triage |
| `admissions-helpdesk` | Answers applicants from a sample college prospectus in Kannada or English, with numbered sources | Any request to act (visit, fee waiver, seat), and questions the prospectus does not cover |

Workflow approval steps wait for a person by default. The packs also set `requireHuman`, so theirs keep
waiting even if the workspace turns approval off for `workflow.node.approval`.

What the packs do not do: no email or message is sent, no payment is made and no command is run. Their
outputs only appear in the run record. Their agents have no tools and no skills; knowledge search is
a separate workflow step.

Needs: a model for your workspace, and the knowledge base for the support, triage and admissions packs. The packs add
five workflows and six agents, which count towards your plan's limits.

The pack definitions are JSON files in `core/templates/src/main/resources/use-cases/`. To use your own
policies, purchase orders or ideal-customer profile, edit the installed documents and agent instructions.
The results come from a language model: check them before acting.

To try the packs end to end against a local model (needs Docker):

```sh
cd core
mvn -pl app -am verify -Pit -Dit.test=UseCasePacksIT \
  -Dtest=NoUnitTests -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false \
  -Dusecase.llm.base-url=http://localhost:11434 -Dusecase.llm.model=<model>
```
