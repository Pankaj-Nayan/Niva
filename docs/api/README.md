# API

| File | Contents |
|---|---|
| [`openapi.json`](openapi.json) | Specification of the backend's REST API. The frontend's types are generated from it |
| [`niva.postman_collection.json`](niva.postman_collection.json) | The same API for Postman, without the tool API for the AI service |

**Postman:** import the collection, set its variables `email` and `password`, and send *Log in with email and password*
once. The token is stored and used by all other requests. It is valid for 15 minutes; after that, send *Rotate the
refresh token* or log in again.

**After changing the API:**

```bash
cd backend && ./mvnw test -Dtest=OpenApiDocsIntegrationTests -Dopenapi.update=true
cd ../frontend && npm run api:types
cd .. && python docs/api/postman.py
```

The builds fail if one of these files is outdated. The [module documentation](../modules/all-docs.adoc) works the same
way: `./mvnw test -Dtest=ModularityTests -Dmodulith.update=true`.
