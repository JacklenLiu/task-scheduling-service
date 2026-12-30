# Task Scheduling Service

## Run locally

Use JDK 21 and Docker Compose. Run these commands from the project root.

```sh
docker compose up -d
docker compose ps
docker compose exec rocketmq-broker sh mqadmin clusterList -n rocketmq-namesrv:9876
```

MySQL runs `init.sql` on first initialization of the database volume.
Wait for MySQL to be healthy and for `broker-a` to appear in the cluster list.
Create the topic on first setup, then start Spring Boot on the host.

```sh
docker compose exec rocketmq-broker sh mqadmin updateTopic \
  -n rocketmq-namesrv:9876 -b 127.0.0.1:10911 -t task-schedule-topic
./mvnw spring-boot:run
```

The API runs at http://localhost:8080 and the RocketMQ Console at http://localhost:8088.
The broker advertises the host loopback address. The Console shares the broker's
network namespace and uses the AMD64 image, which requires emulation on Apple Silicon.

## Postman collections

Import both JSON files from [postman](postman/). Use the Collection Runner
with one iteration, the default request order and no environment selected.
The collection variable `baseUrl` defaults to `http://localhost:8080`.

1. [Task API](postman/01-Task-API.postman_collection.json) creates two tasks,
   checks retrieval, pagination and cancellation, and cancels both tasks.
   The validation tests expect HTTP 400, 404 or 409 for invalid requests.
2. [Task Dispatch](postman/02-Task-Dispatch.postman_collection.json) schedules
   a task five seconds ahead, polls for `triggered` for up to 45 seconds and
   verifies that cancellation then returns HTTP 409.

Use a local test environment. Each run generates unique task IDs and leaves
records in MySQL. The second collection publishes a real RocketMQ message.
To inspect it in the Console, search `task-schedule-topic` by the returned `taskId` as the message key.

## Automated tests

Run the dispatcher and API error handling tests without Docker.

```sh
./mvnw -Dtest=TaskDispatcherTest,ApiExceptionHandlerTest test
```

To verify actual message receipt, leave the Docker services running with the
topic configured. Stop the standalone Spring Boot application so only the test
scheduler processes tasks. The integration test starts its own application
on a random port and uses the configured database and broker.

```sh
./mvnw -Dtest=TaskConsumerIT test
```

## Scheduling behavior

MySQL stores UTC timestamps. The scheduler polls every second and claims up
to 20 due tasks per batch. Each claim has a unique token and a 60-second
lease. Only pending tasks can be cancelled. Redis caches triggered, cancelled
and failed task details for five minutes.

After a send failure, retries wait 5, 10, 20, 40 and then 60 seconds each.
The scheduler allows up to 10 retries, including claims after lease expiry.
A failed task has no confirmed delivery. A timeout or crash after publishing
can cause duplicate messages, so consumers should deduplicate by `taskId`.
