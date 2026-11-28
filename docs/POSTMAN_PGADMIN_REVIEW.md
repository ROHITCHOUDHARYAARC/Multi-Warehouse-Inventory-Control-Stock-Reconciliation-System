# Demonstrate Postman requests in pgAdmin

This demonstration uses the API Gateway and the inventory PostgreSQL database. pgAdmin is a database management tool: it displays the records saved by PostgreSQL; it is not the database itself.

## Before the review

Start the project as described in [SECOND_REVIEW_DEMO.md](SECOND_REVIEW_DEMO.md). The gateway is at `http://localhost:8082`. The local Compose setup also exposes a connection to the project database at `127.0.0.1:15432`, avoiding a conflict with Windows PostgreSQL on port 5432.

In Postman, select **Import** and import `backend/postman/Postman-pgAdmin-Review.postman_collection.json`. Open the imported collection's **Variables** tab:

- Check `baseUrl` is `http://localhost:8082`.
- Set `email` to your administrator email, such as `admin@inventory.local`.
- Set the local/current value of `password` to your administrator password. For a fresh local development database the seeded password is `Inventory@2026`; an existing database may have different credentials. Keep passwords and tokens out of exported or shared collections.

Open pgAdmin. If this PostgreSQL server is not registered, right-click **Servers**, choose **Register → Server**, and provide:

- **Name:** `Inventory PostgreSQL` (any label is fine).
- **Host:** `127.0.0.1` (when pgAdmin runs on the same computer).
- **Port:** `15432`.
- **Maintenance database:** `multi_warehouse_inventory_db`.
- **Username:** `inventory_app`.
- **Password:** the PostgreSQL password configured as `POSTGRES_PASSWORD` in the project root `.env`. If the database was initialized earlier with a different password, use that existing database password.

This host address assumes pgAdmin runs on your computer, not inside a Docker container. After connecting, expand **Databases → multi_warehouse_inventory_db → Schemas → public → Tables → categories**, or open **Tools → Query Tool** for that database.

## Live demonstration

1. In Postman run **1. Login - save JWT**. It saves the token for the other requests. Explain that requests go to the gateway and authenticated requests include a bearer token.
2. Run **2. Create category**. The response includes the new category's `id`, `name` and `status`; its ID is also saved as `categoryId` in the collection. The name is unique for each run.
3. In pgAdmin Query Tool, run the query below. Find the new `Faculty demo ...` row. To show the exact record, copy its ID from the Postman response and replace the example UUID in the second query.

   ```sql
   SELECT id, name, description, status, created_at
   FROM public.categories
   WHERE name LIKE 'Faculty demo%'
   ORDER BY created_at DESC;
   ```

   ```sql
   SELECT id, name, description, status, created_at, updated_at
   FROM public.categories
   WHERE id = 'replace-with-the-category-id-from-postman';
   ```

4. Run **3. Read category** and show the returned data.
5. Run **4. Update category**, then run the pgAdmin query again. The name ends in `updated`, and the description changes.
6. Run **5. Delete category - soft delete**, then run the query again. The row remains with status `INACTIVE`, preserving history.
7. Run **6. Gateway health** repeatedly and compare `data.instanceId` values to show the two backend instances. Eureka at `http://localhost:8761` also shows service registrations.

The same database can be inspected with pgAdmin's table viewer; refresh the view after each change. The collection's **Test Results** tab shows its assertions for login and each CRUD operation. The create request writes a demonstration category and the delete request leaves it inactive; use a local demonstration database.

## What to say

> “Postman sends an HTTP request to the gateway. A backend instance validates the JWT and performs the operation. PostgreSQL stores the resulting data, and pgAdmin lets us inspect the same row. When the gateway selects different backend instances, both work with the same inventory database.”

The identity, catalog and transfer business logic still runs in the inventory backend; do not describe those folders as fully extracted services. The separate notification event processor uses its own database, not the `categories` table shown here.
