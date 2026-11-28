# SOA delivery guide

Run the local stack with `Copy-Item .env.example .env`, replace both placeholders, then `docker compose up --build`.
The public endpoint is Gateway at `http://localhost:8080`; Eureka is `:8761`, Config Server `:8888`, and Kafka is internal.

The compatibility backend publishes committed stock facts to `inventory.stock.changed.v1`. Notification is the choreography consumer. REST remains the synchronous request/response interface; a SOAP adapter is a separate integration boundary and must not share the backend database.

For cloud deployment, build/push immutable images, run `terraform init`, `terraform plan -var container_image=<ecr-uri@digest>`, review, then apply through a protected CI environment. Secrets belong in AWS Secrets Manager, never in compose, Terraform state, Git, or frontend variables.
