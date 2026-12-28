# History: replacing the client scripts

`timvw-rust` was built to replace the post-processing scripts that
[openai-client-base](https://github.com/genai-rs/openai-client-base) and
[langfuse-client-base](https://github.com/genai-rs/langfuse-client-base) ran on top of stock `-g rust`, by moving every
fix into the generator. This page keeps that history: what each rendering replaced. What the generator renders today
is the [mapping](mapping/README.md).

**Status:** openai-client-base and langfuse-client-base generate without scripts (Milestones 2 and 3, up to 0.17),
the plugin owns its Rust layer (0.20), and 0.21 renders the documented [mapping](mapping/README.md) with the changes
of [decisions.md](decisions.md); 0.22 fixes types the JSON did not decode to and parameters typed as text; 0.23 adds typed response headers and fixes
null-only schemas and doc links; 0.24 adds typed error headers and fixes webhooks, model name options and schema
mappings; 0.25 sends through a tower service from the new `timvw-rust-runtime` crate (`httpStack`); 0.26 keeps
credentials in `SecretString`s, adds headers and query parameters per call and a Cargo feature per API group
(`apiFeatures`); 0.27 takes file parameters as `timvw_rust_runtime::Upload`s, streamed and retried; 0.28 takes them in
multipart unions too; 0.29 in model fields, and removes the reqwest-middleware stack; 0.31 renders the models alone or an axum server as
well (`targets`); 0.32 serves event streams, files, text and multipart forms; 0.33 renders dates with jiff
(`dateTimeLibrary`); 0.34 serves bodies of several media types, urlencoded forms and named events; 0.35 renders a server with the
models of another crate (`modelsCrate`) and default methods that answer `501` (`serverDefaultMethods`); 0.36 replaces `useChrono` and `dateTimeLibrary` with
`dateLibrary`, jiff by default; 0.37 serves
deepObject query parameters, multipart file unions and paths with a fixed query; 0.37.1 sends a collapsed string
union parameter as its text; 0.38 types Unix timestamps as `jiff::Timestamp`s; 0.39 decodes a missing required nullable
field as `None`; 0.40 validates and authenticates the server's requests (`serverValidation`, `serverAuthentication`)
and keeps rustdoc from trying every builder's `IsComplete` on every type; 0.41 sends the server's webhooks
(`serverWebhooks`) and a client's webhook functions to `base_path` itself. The
table [below](#what-the-generator-renders-differently-from--g-rust) records what each rendering replaced in the
client repositories' scripts.

## 0.43.1

- **A component elsewhere in the spec no longer renames union variants.** With `titleNaming=false`, a nullable string
  component (`anyOf: [string, null]`) could take the name of the string variant of other unions with it: when the
  OpenAI spec of 2026-12-23 added `first_id` and `last_id`, `PersonalityEnum::Text` and ten others became `String`.
  They are `Text` again.

## 0.43.0

- **`schemaRenames` renames component schemas.** `Old=New` entries rename a schema, and point every reference and
  discriminator mapping at the new name, before the other spec rules and the naming. It is for two different schemas
  that get one Rust name, which fails generation because the generator does not pick one of them: the OpenAI spec of
  2026-12-09 has `Model` (an object) and `model` (a string), both `Model` in `model.rs`; with `model=ImageModel` the
  client generates again. An entry for a schema that is not in the spec fails. See
  [`schemaRenames`](options.md#schemarenames).
- **A model with a field named like a std trait method allows clippy's `should_implement_trait`.** Its bon setter
  (`add` of `IncrementalToolUpdateParam` in the OpenAI spec of December 2026) failed `clippy -D warnings`; the model now
  carries `#[allow(clippy::should_implement_trait)]`, which bon carries over to the builder.

## 0.41.0

- **Breaking: a client's webhook function sends to `base_path` itself.** A webhook of the spec (`webhooks`, OpenAPI
  3.1) posted to `{base_path}/{webhook name}`; it now posts to `base_path`, the whole URL a receiver registers (as in
  OpenAI's dashboard). With `timvw_rust_runtime::webhooks::StandardWebhooksLayer` (runtime 0.4.2, feature
  `webhooks`) on the configuration's client, what it sends is signed as Standard Webhooks. See the
  [migration guide](guides/migration.md#webhook-functions-send-to-base_path).
- **The server sends webhooks (`serverWebhooks`).** `server::webhooks` has a `Webhook` enum with a variant per
  webhook of the spec, holding its payload, `WebhookEndpoint` (a receiver's URL, the runtime `Client` to send with,
  the webhooks it wants) and `send`: one `POST` of the JSON through the endpoint's client, whose layers sign it (the
  re-exported `StandardWebhooksLayer`) and retry it. A receiver checks it with the re-exported `verify`. The crate
  then depends on `timvw-rust-runtime` 0.4.2 with `webhooks`. See the
  [server guide](guides/server.md#webhooks-serverwebhooks) and the [design](design/server-webhooks.md).

## 0.40.0

- **rustdoc no longer tries every builder's `IsComplete` on every type.** bon's finish function (`build()` of a
  model's builder, `call()` of a function's) requires `S: <state module>::IsComplete`, a trait with a blanket impl,
  one per builder. That bound makes the trait reachable from the public API, so rustdoc tried each of those blanket
  impls on each struct and enum it documents: the number of builders times the number of types. For
  openai-client-base (3,200 builders, 8,700 types) the docs took more than 40 minutes and 24 GB, where docs.rs allows
  15 minutes and 6 GB. bon's finish function is
  private now (`build_internal`, `call_internal`), and the generator adds the public `build()` and `call()`, bounded
  by the state of each required member (`S::Model: IsSet`) instead. Calls do not change. openai-client-base's docs
  take about a minute and 9.5 GB (macOS, peak RSS), still more than docs.rs's default. See [`bonBuilders`](options.md#bonbuilders).
- **The server validates requests (`serverValidation`).** The option, reserved until now, checks every request that
  decodes against the spec's validation keywords before the implementation is called: its path and query parameters
  (`query.limit`), the fields of a form body and the models of a JSON body (`body.messages[0].content`), with the
  models' own `validate()` and the same checks for the parameters. A request that breaks one is answered by
  `ErrorHandler::invalid_request` with `RequestError::invalid`: a `400` whose default body lists every error under
  `errors`. The request structs, form structs and body enums with something to check implement `Validate`. It needs
  `validateMethods`; a `pattern` on a parameter makes the crate depend on `regex`. Without the option nothing changes.
  See the [server guide](guides/server.md#validation-servervalidation).
- **The server authenticates requests (`serverAuthentication`).** The server reads the credentials of the spec's
  security schemes (bearer tokens, HTTP basic, API keys in a header, query parameter or cookie) and gives them, with
  the operation's requirements (alternatives of schemes with their scopes), to an `Authenticator` of yours before it
  decodes the request. An operation with security gets the `Claims` it returns as a parameter of its trait method, an
  `Option` of them when its security is optional; an operation without security keeps its signature. A request
  without credentials, or one `authenticate` turns down, is a `401` or `403` (`Authenticator::unauthorized`, with a
  `WWW-Authenticate` challenge by default). Without the option nothing changes. See the
  [server guide](guides/server.md#authentication-serverauthentication) and the
  [design](design/server-authentication.md), which compares LiteLLM, Bifrost and `rust-axum`.

## 0.39.0

- **A required nullable field that is missing decodes as `None`.** A model property that is required and nullable is
  an `Option<T>` that is written as `null` when `None`, as before, and now also reads as `None` when the body leaves it
  out, as it reads `null` (`#[serde(default)]`; it was `deserialize_with = "Option::deserialize"`, which made the field
  mandatory). Strict on output, lenient on input: servers leave out fields that their spec requires as nullable, as
  OpenAI's `gpt-5-mini` does with the `logprobs` of a chat completion choice, and the whole body failed to decode
  (`` missing field `logprobs` ``). Unix timestamps (`with = "super::unix_time::option"`) and the fields of inline
  variants (which already read a missing field as `None`) follow the same rule. A required field that cannot be null
  still has to be there. The types and `new()` do not change; the axum server reads such a field of a request the same
  way. OpenAI's Python SDK (`Optional[T] = None`) and async-openai (a plain `Option<T>`) accept a missing field too; stock `-g rust` makes them
  mandatory as 0.38 did. [`optionalProperties`](options.md#optionalproperties) is no longer needed to decode a body
  without a required nullable property, only to leave it out of a request.
  See [`schema.nullable`](mapping/schema.md#schemanullable).

## 0.38.1

- The release of 0.38.0 stopped at a test of its own (an assertion that took the crate name
  `serde_path_to_error` for an error), after its image was pushed and before Maven Central: 0.38.0 is an image only,
  and 0.38.1 is the same generator, on Maven Central too.

## 0.38.0

- **Breaking: a Unix timestamp is a `jiff::Timestamp`.** With `dateLibrary=jiff` (the default), a model property of
  `type: integer` or `type: number` with `format: unixtime` (OpenAI's `created_at`, `expires_at`) is a
  `jiff::Timestamp`, an `Option` of one when it is optional or nullable. The JSON stays a number of seconds: the crate
  gets public serde functions in `models::unix_time`, named by `#[serde(with = "...")]` on each field. An `integer`
  is written as whole seconds, a `number` keeps its fraction, and both read either. A value that is no time in
  seconds (milliseconds) fails to decode. With `chrono` and `string`, and for array items, map values, parameters,
  headers and union variants, the number stays. See the
  [migration guide](guides/migration.md#unix-timestamps-are-jifftimestamps) and
  [`schema.format.unixtime`](mapping/schema.md#schemaformatunixtime).

  What the servers send was checked first: OpenAI answers with integers of seconds in chat completions, responses
  (also where its spec says `number`), models and streams, and Ollama's OpenAI-compatible endpoints write Go
  `time.Unix()` integers everywhere, so nothing needs a more lenient reading.

## 0.37.1

- **A collapsed string union parameter goes out as its text.** In a 3.0 spec, an inline `oneOf` of single-value
  string enums (`asc` or `desc`) collapses to a `&str`, but the client still sent it as its JSON, quoted
  (`order=%22asc%22`), and as a query parameter twice. It is a string now: `order=asc`, once. OpenAI's spec is 3.1,
  where the union is kept as a type with a text form, so openai-client-base is not affected.

## 0.37.0

The server serves what 0.36 left out, and so every operation of the OpenAI spec (388 with openai-client-base's
options):

- **deepObject query parameters** are read into their type (`HashMap<String, String>`, a model) from the pairs the
  client's `parse_deep_object` writes: `metadata[key]=value`, `created[gt]=10`, `created[tags][0]=a`, each value read
  as the type at its place asks. A value that does not fit is a `400`.
- **A query parameter of a union of scalars** (OpenAI's `order`: `asc` or `desc`) is read from its text, as the
  union's JSON string, else as JSON.
- **A multipart field whose union has a file variant** (OpenAI's videos and skills: a file or a reference) is an enum
  of its own, `<Operation><Field>`, with a `FilePart` for a file, a `Vec<FilePart>` for an array of files (parts named
  `files[]` when the spec says so) and the union's other variants; it was decoded as JSON, so a file was a `400`.
- **Paths with a fixed query** (`/responses/{response_id}?beta=true`) are routed on their path: one handler per path
  and method calls the operation whose fixed query the request has, else the one without a fixed query, else answers
  `404`. They were routed on a path with `?beta=true` in it, which no request matches. The generated handlers
  (`handle_<operation>`) are `pub(super)`, for that dispatch.

[`deepObjectQueryParameters`](options.md#deepobjectqueryparameters) and
[`resetQueryParameterStyle`](options.md#resetqueryparameterstyle) apply to every target (they were the client's): they
decide how query parameters go on the wire, so a server takes the client's values.

A server-only crate with [`apiFeatures`](options.md#apifeatures) whose models hold an upload (a file union) makes
`timvw-rust-runtime` optional, enabled by the `<group>-types` features of those models, as a client crate does; it
was always on, and a feature set without those models got cargo's `unused_dependencies` warning.

Breaking for a server implementation without `serverDefaultMethods`: the operations newly served are methods of the
traits, and a multipart field of a file union changes type from the union to its enum.

## 0.36.0

Breaking: one option, [`dateLibrary`](options.md#datelibrary), picks the types of `date` and `date-time`: `jiff`
(`jiff::civil::Date`, `jiff::Timestamp`; the default), `chrono` (`chrono::NaiveDate`,
`chrono::DateTime<chrono::FixedOffset>`; generation warns that chrono is unmaintained, RUSTSEC-2026-0543) or `string`
(`String`, no date dependency). It replaces `useChrono` and `dateTimeLibrary`, which fail generation with the value to
use instead. A crate that set neither moves from chrono to jiff; `dateLibrary=chrono` keeps chrono. The
[migration guide](guides/migration.md#from-chrono-to-jiff) has the before and after.

## 0.35.0

[`modelsCrate`](options.md#modelscrate) renders a server (`targets: ["server"]`) with the models of another crate,
typically the client crate generated from the same spec: `models` re-exports `<crate>::models`, no model is rendered,
and with `apiFeatures` each group's `<group>-types` enables the crate's. [`modelsCrateVersion`](options.md#modelscrateversion)
and [`modelsCratePath`](options.md#modelscratepath) say where the crate comes from.

[`serverDefaultMethods`](options.md#serverdefaultmethods) gives every trait method a default returning
`ServerError::not_implemented`, which the default `ErrorHandler::server_error` answers with a `501`: a mock or a
partial server implements only the operations it serves. `ServerError::not_implemented` and
`ServerError::not_implemented_operation` are there without the option too.

[`webhookModule`](options.md#webhookmodule) is a model option now (it was the client's): it names the API group, and
so the Cargo feature, of the webhook payload models. A server's helpers that only some operations use no longer
warn as dead code when the enabled features compile none of those operations.

Client fix: a function returning a `String` whose response is declared with a media type that is neither JSON nor
`text/plain` returns the body as it is; it failed with "cannot be converted to `String`". OpenAI's
`create_realtime_call` answers `application/sdp`, so openai-client-base's `create_realtime_call` and
`create_realtime_call_sdp` failed on every answer.

## 0.34.0

The server serves a request body that declares media types of more than one kind as an enum, `<Operation>Body`, with
a variant per kind named as the client's [`contentTypeMethods`](options.md#contenttypemethods) function for it
(`Json`, `Multipart`, `Form`, `Text`, `Bytes`, `Sdp`, ...), chosen by the request's `Content-Type`; another media type
is a `415` (`RequestError::status()`, `RequestError::unsupported_media_type`). An `application/x-www-form-urlencoded`
body is a form struct like a multipart one, a list the spec joins (`explode: false`) split as the client joins it. A
string body that is not binary is a `String` whatever its media type (`application/sdp`), as the client sends it; it
was the bytes. An event stream whose event schema has a discriminator names each event by it in an `event:` line, as
OpenAI writes a Responses stream; clients read the `data:` line as before. On the OpenAI spec, 374 operations are
served and 14 left out (multipart file unions, deepObject query parameters, the `?beta=true` paths, and two `order`
parameters without a text form).

With `apiFeatures`, `bon` and `serde_with` are optional dependencies, enabled by the features that compile a user of
them (`_api` for the API functions' builders, a group's `-types` for its models): a feature set that compiles none,
such as no feature at all, no longer gets cargo's `unused_dependencies` warning.

Breaking for a server implementation of an operation whose body is a string under a media type that is not
`text/*` (and not `format: binary`): its `body` is a `String`, not `Bytes`.

## 0.33.0

The `dateTimeLibrary` option picks the date library: `chrono` (the default, unchanged) or `jiff`, whose
`jiff::Timestamp` and `jiff::civil::Date` read and write RFC 3339 with serde and are sent as text with their
`Display`. chrono is unmaintained ([RUSTSEC-2026-0543](https://rustsec.org/advisories/RUSTSEC-2026-0543)); a crate
can now move off it. A `date-time` path parameter of either library is percent-encoded. See
[`dateTimeLibrary`](options.md#datelibrary) and the [migration note](guides/migration.md#from-chrono-to-jiff).

## 0.32.0

The server (`targets: ["server"]`) serves the operations 0.31 left out for their media types: a `text/event-stream`
response is an `EventStream` of its event type, written as the `data:` lines the client's typed event streams read
(`.done()` adds `data: [DONE]`); a `multipart/form-data` body is a form struct per operation with a `FilePart` per
file; a `text/*` body or response is a `String`; anything else is the bytes of a request and a `Binary` (bytes or a
stream, media type settable) of a response. A status with JSON and an event stream has a variant for each
(`Status200`, `Status200Stream`). The server-only crate gets `futures-util` when it streams and axum's `multipart`
feature when it reads forms; it still needs no `timvw-rust-runtime`. With both targets and `typedEventStreams`,
`futures-core` is the `client` feature's. Still left out: urlencoded forms, request bodies of more than one kind and
multipart file unions. On the OpenAI spec, 369 operations are served and 19 left out. See the
[server guide](guides/server.md#request-and-response-bodies).

## 0.31.0

The `targets` option chooses what a crate holds: the models alone, the client (the default, unchanged), an
[axum](https://docs.rs/axum) server, or a client and a server behind the Cargo features `client` and `server`. The
server has a trait per API module with a native async method per operation, a request struct and a response enum per
operation, typed headers shared with the client (the new `headers` module) and one `router`; a request that does not
decode gets a 400 shaped by an `ErrorHandler`. Operations that are not JSON (event streams, multipart, files) are left
out of the server with a warning for now. An option of a target that is not in `targets` fails generation. See the
[server guide](guides/server.md).

## 0.30.2

With `apiFeatures` and `responseFunctions`, an operation gated on its own feature (in an API module that other features
share) now gates its typed headers whole: the `<Operation>ResponseHeaders` and `<Operation>ErrorHeaders` struct and its
`from_headers` and `From<&HeaderMap>` impls. Before, only the struct was gated, so a build with the module's other
feature and without the operation's failed to compile. The `header_value` and `header_list` helpers allow `dead_code`,
for a feature set without any typed headers.

## 0.30.1

`optionalProperties` addresses properties of objects nested under a component property, with entries of more than two
segments: `ResponseUsage.input_tokens_details.cache_write_tokens` makes `cache_write_tokens` of the inline
`input_tokens_details` object optional (its generated model, `ResponseUsageInputTokensDetails`, is no component, so it
could not be listed). A step descends into an inline object, a `$ref` to a component (the change then applies
wherever the component is used) or a nullable wrapper of either; a step that names no property or no object fails
generation, naming the entry and the step. `Schema.property` entries behave as before.

## 0.30.0

A required property that can be null and is listed in `stringProperties` is an `Option<String>` that decodes `null`
(see [migration](guides/migration.md#from-029-to-030)). The new option `optionalProperties` makes properties the spec marks
required, but the API leaves out, optional.

- `stringProperties` and `fileProperties` fail generation on an entry that names no property (before, it was only
  logged), and keep the underscores of a command-line value, so a snake_case property such as
  `Usage.cache_write_tokens` matches (before, an underscore stood for a space).
- `stringProperties` replaced the listed property with a bare `type: string` and dropped its nullability: a required
  `anyOf: [..., {type: "null"}]` was a `String`, which fails to decode `null`. The replacement keeps it nullable
  (`nullable: true`, or `null` among the types or a `null` branch, through references), so a required one is an
  `Option<String>` with `deserialize_with = "Option::deserialize"` and an optional one follows
  [`schema.nullable`](mapping/schema.md#schemanullable). openai-client-base: `Response.instructions` and
  `CreateCompletionRequest.prompt`, `String` before, are `Option<String>`; `Response::new` and
  `CreateCompletionRequest::new` take an `Option<String>`. langfuse-client-base sets no `stringProperties` and is
  unchanged.
- Without `stringProperties`, a property that an `allOf` part adds as a reference to a union of a string and a list,
  and a required `anyOf: [<such a union>, {type: "null"}]`, were already typed: `Option<models::InputParam>` and
  `Option<models::ResponseAllOfInstructions>` (an enum of `Text(String)` and `InputItemList(Vec<models::InputItem>)`)
  for openai-client-base's `CreateResponse.input` and `Response.instructions`. Tests now cover both, and that a union
  of strings only keeps its mapping. openai-client-base renders them as `String` because its config lists them in
  `stringProperties`; dropping the two entries gives the typed fields.
- `optionalProperties` (new) removes `Schema.property` entries from the `required` list of the schema and of its
  inline `allOf` parts, so they are `Option`s skipped when `None`; a required nullable one becomes optional and
  nullable (`Option<Option<T>>`), and an entry that names no property fails generation. It replaces patching the spec
  for properties the API omits; openai-client-base needs it for `OutputTextContent.logprobs`,
  `ResponseTextDeltaEvent.logprobs`, `ResponseUsageInputTokensDetails.cache_write_tokens` and
  `Response.access_programs`, without which real responses fail to decode.

## 0.29.0

The reqwest-middleware stack is removed: every client sends through `timvw-rust-runtime` (see
[migration](guides/migration.md#from-028-to-029)). Generated clients need `timvw-rust-runtime` 0.4 (`^0.4`).

- `httpStack` is a removed option: setting it, to any value, fails generation and points to the migration guide. The
  output of the default (tower) stack is unchanged by the removal, byte for byte.
- A model's file field (`format: binary`, one file, an array or a map, optional or nullable) holds
  `timvw_rust_runtime::Upload` instead of `PathBuf` (openai-client-base: `CreateContainerFileBody.file`). It is
  `#[serde(skip)]`; a required single file rejects JSON (`deserialize_with`). `new` and the bon setters take
  `impl Into<Upload>`. With `apiFeatures`, the `-types` features of such models depend on the runtime.
- With `bonBuilders=false`, every API function takes a last `options: Option<&RequestOptions>` argument.
- The generated API docs (`docs/<Api>.md`) list the per-call `options` argument of every operation, with a call in the
  builder or positional form.
- Generated functions declare `Configuration.base_path` to the request builder, so `RequestOptions::base_url`
  (runtime 0.4) replaces it for one call.
- The generated `Cargo.toml` declares `rust-version = "1.88"`, the runtime's. CI and `WasmTest` check the runtime and
  generated crates on Rust 1.88, natively and for `wasm32-unknown-unknown`.
- `apis::Error::Io` and its `From<std::io::Error>` are removed: nothing produced them since 0.27.
- A removed option fails with an empty value too (an empty `jsonValueSchemas` was ignored).
- Runtime 0.4.0: `RequestOptions::base_url` and `RequestBuilder::base`; per-call `RequestOptions` win over
  `ProviderLayer` (its headers and query parameters do not replace the call's, and it does not move a call with a base
  URL of its own); the `retry` feature passes clippy on Rust 1.88 without `tracing`.

## 0.28.0

The file variant of a multipart union holds a `timvw_rust_runtime::Upload` with the default `httpStack=tower` (see
[migration](guides/migration.md#from-027-to-028)). Generated clients need `timvw-rust-runtime` 0.3.1 (`^0.3.1`).

- A multipart union with a file variant (`multipartHelper`) holds `Upload` (`Vec<Upload>` for an array of files)
  instead of `PathBuf`: bytes, streams and files, on WebAssembly too. The variants are `#[serde(skip)]` (an upload has
  no JSON form); the unions keep their derives, as `Upload` is `PartialEq` (runtime 0.3.1). They get `file(..)` and
  `files(..)` constructors and `From` conversions from `Upload` and `PathBuf`, and with `bonBuilders` the setter takes
  anything that converts into the union.
- With `apiFeatures`, a `-types` feature whose models hold an upload depends on the runtime.
- Runtime 0.3.1 adds `timeout::TimeoutLayer`, a request timeout with the crate's timer (tokio natively, `setTimeout` on
  WebAssembly), and `RetryPolicy::retry_timeouts`; its docs build with any feature set and target.
- `httpStack=reqwest-middleware` renders what 0.27 rendered, byte for byte.

## 0.27.0

File parameters become `timvw_rust_runtime::Upload`s with the default `httpStack=tower` (see
[migration](guides/migration.md#from-026-to-027)); a builder call that passes a `PathBuf` compiles unchanged. Generated
clients need `timvw-rust-runtime` 0.3 (`^0.3`), which also adds `ProviderLayer`, reads `Retry-After` dates and builds
for WebAssembly. openai-client-base 0.32.0 and langfuse-client-base 0.23.0 are generated with it.

### Uploads and downloads

- A file parameter (a multipart part, an array of them, or an `application/octet-stream` body) is an `Upload`: a
  path, bytes, a reader or a stream. The bon setter takes `impl Into<Upload>` (`#[builder(into)]`; an array takes
  any iterator of them).
- `multipartHelper`'s `add_file_to_form` is async and streams the file with tokio instead of `std::fs::read`; a
  multipart union with a file variant keeps its `PathBuf` model and streams it the same way. Without the helper, and
  for a file body, the code no longer opens files itself (`TokioFile`, `FramedRead`): the crate depends on the
  runtime's `fs` feature instead of `tokio` and `tokio-util`.
- A file is sent with a `Content-Length` (the whole multipart form too), its part typed from its extension, and a
  retry opens it again: the runtime's `Body::try_clone` makes a fresh body from a replayable `Upload`.
- The runtime adds `Response::save_to` (a temporary file, synced and renamed: never half a download),
  `Response::into_async_read` and `Events::idle_timeout` for streams that stall.
- `httpStack=reqwest-middleware` renders what 0.26 rendered, byte for byte.

### WebAssembly

- A tower client builds for `wasm32-unknown-unknown` with its default features. The runtime puts what differs behind
  `#[cfg(target_family = "wasm")]`: reqwest's `fetch` backend; `MaybeSend`/`MaybeSync` bounds (`Send`/`Sync`
  natively, nothing there) and a `LocalBoxCloneService` as `HttpService`; retries and `idle_timeout` on the host's
  `setTimeout` with `web-time` clocks, so a retry still backs off and honours `Retry-After`; no tokio, no files (a path
  upload fails when sent).
- The generated code bounds `EventStream::from_bytes` by `MaybeSend`; `Cargo.toml` adds uuid's `js` feature on
  `wasm32-unknown-unknown`. CI checks the runtime and a generated petstore for wasm32, and runs the runtime's wasm tests
  in Node.js.

### Runtime 0.3

- `ProviderLayer`: sends the same API to another provider (an OpenAI-compatible service, a proxy, a deployment): it
  replaces the base URL (the provider's own, or the generated one declared with `rewrite_from`), rewrites the path
  with `map_path` and sets headers and query parameters. Provider-neutral, without presets.
- `RetryPolicy` reads `Retry-After` as an HTTP date too, and the server's wait once into a deadline counted from when
  the response arrived, so reading a `429` body for `permanent_429` no longer adds to the wait.
  `server_directed_429(true)` retries a `429` only when the server says when.
- `Upload` (bytes, files, readers, streams, `from_fn`; `slice`, `name`, `media_type`), `Body::try_clone`,
  `Response::save_to`, `Response::into_async_read`, `Events::idle_timeout` and `Error::is_io()`; features `fs`
  (default) and `time` (turned on by `retry`). See the [runtime's changelog](../runtime/CHANGELOG.md).

### Smaller changes

- `EventStream::idle_timeout(duration)` (tower), forwarding to the runtime's `Events::idle_timeout`; the crate depends
  on the runtime's `time` feature.
- With `apiFeatures`, an API module whose functions are gated one by one carries `#![allow(unused_imports)]` (tower),
  so a hand-written `lib.rs` needs no allow of its own.

## 0.26.0

The credentials of `Configuration` become `SecretString`s with the default `httpStack=tower`: openai-client-base and
langfuse-client-base change where they set a token (see [migration](guides/migration.md#from-025-to-026)). Generated
clients need `timvw-rust-runtime` 0.2 (`^0.2`), which also retries with jitter, honours longer `Retry-After`s and
can leave permanent `429`s (OpenAI's `insufficient_quota`) unretried.

### Credentials

- `bearer_access_token`, `oauth_access_token`, the password of `basic_auth` and `ApiKey::key` are
  `secrecy::SecretString`s, as async-openai keeps its key; the username and the key's prefix stay `String`s.
  `configuration::SecretString` and `configuration::ExposeSecret` re-export the runtime's (`timvw_rust_runtime`
  re-exports `secrecy`). `Debug` still prints `[REDACTED]`.
- The generated code exposes a secret only where it builds the header, query parameter or cookie, and sends the
  `Authorization`, api-key and `Cookie` headers marked sensitive, through the runtime's new
  `RequestBuilder::sensitive_header`.
- `httpStack=reqwest-middleware` renders 0.25's output: the credentials stay `String`s.

### Per-call request options

- With `httpStack=tower` and `bonBuilders`, every operation's builder takes `.options(&options)`, a
  `timvw_rust_runtime::RequestOptions` (re-exported as `apis::RequestOptions`) with extra headers and query
  parameters, as async-openai's `RequestOptions` (without its path override). The function applies them last, after
  its parameters, authentication, `Content-Type` and `Accept`: each header replaces the request's values of that name,
  the query parameters are appended. The `_response` twins and the methods of `contentTypeMethods` and
  `typedEventStreams` take them too. An operation with a parameter named `options` names it `request_options`.
- The runtime adds `RequestOptions` and `RequestBuilder::options`.
- `httpStack=reqwest-middleware` and `bonBuilders=false` render 0.25's output.

### `apiFeatures`

Off by default, and off the output is byte for byte what it was (both HTTP stacks, every test spec and the OpenAI
spec). Nothing to migrate.

- `apiFeatures=true` gives the crate a Cargo feature per tag, with a `-types` twin compiling only the tag's models
  without the HTTP client, plus `types` and `full` (a default feature), as async-openai 0.43 has
  ([guide](guides/api-features.md)). `apiFeaturesFile` groups operations by tags and path prefixes instead, which
  openai-client-base needs for its 60 untagged operations (`/organization`, `/containers`, `/chatkit`, ...).
- A group's models are found from the spec: every schema its operations reach through `$ref`, discriminator mappings
  included. A group that takes part of an API module gates the module's functions one by one; the modules do not
  change.
- openai-client-base with async-openai's 29 groups: `responses` compiles 851 of the 3,131 models, in 19 s instead of 77 s
  for the crate (dev build), and `responses-types` none of the HTTP stack. Every feature compiles alone.

## 0.25.0

The client's HTTP stack becomes an option, `httpStack`, whose default changes: openai-client-base and
langfuse-client-base change in their dependencies, `Configuration.client` and the transport variants of `apis::Error`
(see [migration](guides/migration.md#from-024-to-025)).

### `httpStack` and `timvw-rust-runtime`

- `httpStack=tower` (the default) sends every request through `timvw_rust_runtime::Client`: a tower service from
  `http::Request<Body>` to `http::Response<Body>`, reqwest unless replaced with `Client::from_service`, wrapped in tower
  layers with `Client::layer`. The runtime is a crate of its own in [`runtime/`](../runtime/README.md), released with
  its own version (`timvw-rust-runtime-v*` tags) through release-plz; the generated `Cargo.toml` asks for
  `^<runtimeVersion>` (default `0.1`), and `runtimePath` adds a path dependency for an unreleased runtime.
- The templates did not change shape: the runtime's `RequestBuilder` and `Response` have the methods of reqwest's
  that the generated code calls (`query`, `header`, `bearer_auth`, `basic_auth`, `json`, `form`, `body`, `multipart`;
  `status`, `headers`, `text`, `bytes_stream`), and its `multipart::{Form, Part}` those of reqwest's `multipart`. The
  paths that named reqwest name the runtime instead.
- Clients retry by default: `Client::default()` retries `429`, `408`, `5xx` and failed connections (`Retry-After`,
  exponential backoff, 3 retries), as async-openai does. A request body held in memory, multipart included, is sent again on a retry; a streamed body is
  not retried.
- The runtime logs with `tracing` (feature `tracing`, forwarded by the generated crate): `trace::TraceLayer` opens a
  span per request and logs each response and retry. Its README is a guide to retries, timeouts, logging, middleware
  and limits.
- The server-sent-events parser moved into the runtime (`timvw_rust_runtime::sse`); a generated `apis/sse.rs`
  re-exports `Decoder`, `Event`, `Events` and `DONE` and keeps `EventStream`. With the runtime, a caller streams into
  types of its own: `response.events().json::<T>()`.
- `httpStack=reqwest-middleware` renders 0.24's output.

## 0.24.0

Additions and fixes that change nothing for openai-client-base or langfuse-client-base: their generated code and
docs are the same. Code generated with a model name prefix or suffix renames some union variants (see
[migration](guides/migration.md#from-023-to-024)).

### Response headers

Neither client sets `responseFunctions`, so neither gets typed error headers.

- With `responseFunctions`, an operation whose error responses (`4xx`, `5xx`, `default`) declare `headers` gets a
  struct `<Operation>ErrorHeaders`, made as 0.23.0's `<Operation>ResponseHeaders` is: one per operation, the union of the headers of every error
  status, each an `Option`, a header declared with different types read as `String`. `ResponseContent` gets
  `typed_headers::<H>()`, so `Err(Error::ResponseError(content))` reads them with
  `content.typed_headers::<<Operation>ErrorHeaders>()`; `from_headers`/`From<&HeaderMap>` read any header map. The
  documentation of `<Operation>Error` names the struct. A binary or event-stream operation gets one as well, as its
  errors are a `ResponseContent` too
  ([`header.schema.typed-error`](mapping/header.md#headerschematyped-error)). Without the option, or without declared
  error headers, `ResponseContent` and the API modules render as before; neither client sets the option, so neither
  changes.

### Model names

Neither client sets a model name prefix, suffix or mapping, or a schema mapping.

- With `--model-name-prefix`, `--model-name-suffix` or `--model-name-mappings`, generation no longer fails with
  "parameters of these types are serialized as JSON, but they are no longer structs" when a struct is a JSON
  parameter or request body ([`components.schemas`](mapping/components.md#componentsschemas)). The check, and
  `deprecatedAttributes`, looked for a model's file with `toModelFilename` of its Rust type name, which adds the
  prefix and suffix a second time (`api_api_pet.rs` for `ApiPet` in `api_pet.rs`) and misses a mapped name
  (`search_filter.rs` for `SearchFilter` in `filter.rs`). Both now take the file the model was written to, so
  `deprecatedAttributes` also marks such a model `#[deprecated]`, which it skipped silently. A union in place of the
  struct still fails generation.
- With a prefix or suffix, a union variant no longer carries it, and a string enum branch a union hoists into a
  model gets it once ([`schema.oneOf.variant-names`](mapping/schema.md#schemaoneofvariant-names)): with prefix
  `Api`, `Filter(models::ApiFilter)`, `Text(String)` and `TextVariant(models::ApiLooseTextVariantEnum)`, where
  0.23.0 rendered `ApiFilter(models::ApiFilter)`, `ApiText(String)` and
  `ApiApiTextVariant(models::ApiApiLooseApiTextVariantEnum)`. Code that names such a variant or hoisted enum under a
  prefix or suffix changes; without one nothing does.
- `--schema-mappings Filter=crate::custom::Filter` uses the type it names in place of the schema
  ([`components.schemas`](mapping/components.md#componentsschemas)). Up to 0.23.0 (and in stock `-g rust`) every
  reference still named `models::Filter`, which was not written, so the crate did not compile, and a header
  parameter of it was sent with `to_string()`. Now a field, an array item, a map value, a union variant, a
  parameter, a request body and a response are `crate::custom::Filter` as given, with no model, doc or doc link for
  the schema, and a tagged union selects the variant by its tag value. A parameter of a type in place of an object
  schema is sent as its JSON, as one of a generated struct is (the header and each item of an array query parameter
  too); one in place of any other schema with `Display`. The schema mapping wins over a model name prefix, suffix
  or mapping of the same schema.

### Webhooks

- Without `webhookModule`, the webhooks of a tag go into the API module of that tag after its path operations: an
  untagged webhook into `default_api` next to the untagged path operations
  ([`openapi.webhooks`](mapping/openapi.md#openapiwebhooks)). Up to 0.23.0 (and in stock `-g rust`) the webhooks were
  written over that file, so a spec with untagged path operations and webhooks lost those path operations from
  `default_api.rs` and `docs/DefaultApi.md`. A webhook whose function would take the name of a path method of its
  module fails generation and names `webhookModule`. openai-client-base sets `webhookModule` and langfuse-client-base
  has no webhooks, so neither changes.
- Without `webhookModule`, a tag that only webhooks carry (no path operation has it) gets its module declared in
  `src/apis/mod.rs`, so its functions are part of the crate; up to 0.23.0 `src/apis/<tag>_api.rs` and
  `docs/<Tag>Api.md` were written, but the module was not declared. Every such tag gets its own module, and the
  README's endpoint table lists the webhooks of every module, those that join path operations included
  ([`openapi.webhooks`](mapping/openapi.md#openapiwebhooks)). openai-client-base sets `webhookModule` and
  langfuse-client-base has no webhooks, so neither changes.

## 0.23.0

Additions and fixes that change no type of openai-client-base or langfuse-client-base: their Rust is the same
(neither sets `responseFunctions`, so neither gets typed response headers), and only the generated Markdown under
`docs/` changes.
One rare shape changes type: a union with a branch of any value or `null` next to other branches (see
[migration](guides/migration.md#from-022-to-023)).

### Response headers

- With `responseFunctions`, an operation whose success responses declare `headers` gets a struct
  `<Operation>ResponseHeaders` in its API module, with an `Option` field per declared header, typed as a parameter of
  its schema is (integers, numbers, booleans, strings, `uuid`, RFC 3339 `date-time`, `date`, enum components, and
  comma-separated arrays of those). `response.typed_headers::<<Operation>ResponseHeaders>()` reads it from the
  `ApiResponse` of a `_response` function, and `from_headers`/`From<&HeaderMap>` from any header map. A header that is
  missing or does not parse is `None`; names are matched ignoring case. The struct holds the headers of every success
  status; hop-by-hop headers (`Transfer-Encoding`, ...), `Content-Type` and names that are not HTTP tokens get no
  field
  ([`header.schema.typed`](mapping/header.md#headerschematyped)). This only adds code: `ApiResponse<T>` and the
  `_response` functions do not change, and a spec without declared success headers renders as before. Neither
  openai-client-base nor langfuse-client-base sets `responseFunctions`, so neither changes.

### Generated docs

- A type in the generated Markdown (`docs/<Model>.md`, `docs/<Tag>Api.md`) links only to the doc of the one model it
  names ([`components.schemas.docs`](mapping/components.md#componentsschemasdocs)): `Vec<models::Pet>` and
  `HashMap<String, Vec<models::Kind>>` to `Pet.md` and `Kind.md`, and a webhook's types too. A type that names no
  model (`String`, `Vec<String>`, `std::path::PathBuf`, `serde_json::Value`, an inline enum) has no link. The docs
  linked files that do not exist: `Vec.md`, `String.md`, `std::path::PathBuf.md`, `Models__IncludeEnum.md`,
  `AnyOf.md`, the schema name of an inline response (`deleteEval_200_response.md`) or a name in another case
  (`LiveWebRTCTransport.md` for `LiveWebRtcTransport.md`, which only a case-insensitive file system finds). In
  openai-client-base 188 of 13509 links were broken, in langfuse-client-base 32 of 2677; none are now. The docs
  show a property's type once every rule has applied: `McpCallItemResource`'s `output` and `error` read
  `serde_json::Value`, as in the Rust, where they read `models::AnyOfLessThanGreaterThan`.

### Models and parameters

- A schema of only `null` (`type: 'null'`) or of any value or `null` (`oneOf`/`anyOf: [{}, {type: 'null'}]`) is
  `serde_json::Value`, as `{}` is, as a property, list item, map value, component, union variant, request body,
  response and form field ([`schema.type.null`](mapping/schema.md#schematypenull)). They referenced models that
  were never written (`models::Null`, `models::OneOfLessThanGreaterThan`) and did not compile, and a component of
  `oneOf: [{}, {type: 'null'}]` was an empty struct, which `null` did not decode to.
  `enum: [null]` and a single-entry `allOf` of `type: 'null'` are only `null` too, and a `$ref` branch to a
  component of only `null` makes its union nullable. A union with a branch of any value or `null` next to other
  branches (`oneOf: [{$ref: Obj}, {anyOf: [{}, {type: 'null'}]}]`) is `serde_json::Value`: it was an untagged enum of
  `Obj` and `serde_json::Value`, which decoded the same values. Neither client has such a union.
- A query, path, header or cookie parameter or a form field of only `null` fails generation, naming it: it has no
  `null` to send ([`parameter.schema.null`](mapping/parameter.md#parameterschemanull)), also through a `$ref`, a
  single-entry `allOf`, a list or a map; only what an operation uses is checked. It did not compile before.
- A urlencoded or multipart field of any value (`{}`) is `serde_json::Value`, sent as its JSON text; it was
  `models::serde_json::Value`, which did not compile.

## 0.22.0 (breaking)

Fixes to types the JSON does not decode to, and to parameters typed as text. The configuration does not change.
The [migration guide](guides/migration.md#from-021-to-022) has every breaking change with the code before and after.

### Parameters

- A parameter whose schema is an inline `oneOf` or `anyOf` of one schema and `type: null` (OpenAPI 3.1, such as
  `oneOf: [{$ref: '#/components/schemas/Status'}, {type: 'null'}]`, also with the reference wrapped in one-element
  `oneOf`/`anyOf`/`allOf`s) takes that schema's type and is sent as the plain reference is
  ([`parameter.schema.null-branch`](mapping/parameter.md#parameterschemanull-branch)). It was `Option<&str>` whatever
  the schema, sent as the caller's text. A query, header or cookie one is now `Option<T>` (`Option<models::Status>`,
  `Option<uuid::Uuid>`, `Option<chrono::DateTime<..>>`, ...), required or not, since it is nullable as a
  `type: [T, null]` parameter is, and `None` sends nothing. A caller passes the value instead of its text
  (`.status(models::Status::Published)` instead of `.status("published")`). In openai-client-base,
  `organization_decisionsusage`'s `bucket_width` becomes `Option<models::DecisionsUsageBucketWidth>`.
- A path parameter is never an `Option`: a nullable one (`type: [T, null]`, `nullable: true`, a `null` branch) was
  `Option<..>` and panicked on `None`; it is the type now. A caller drops the `Some(..)`.
- A required nullable header parameter left `None` is not sent, as in the query and a cookie; it was sent with an
  empty value. Nothing changes in the code.
- A form field (urlencoded or multipart) that is a nullable reference (a `null` branch) or a plain `allOf: [$ref]`
  takes the referenced type: a `uuid` or `date-time` one was `models::uuid::Uuid` or `models::chrono::..` and did not
  compile, and a plain `allOf` multipart `date-time` is sent in RFC 3339.

### Models

- List items and map values that can be null are `Option`s at any depth. This covers `nullable: true` (3.0),
  `type: [T, 'null']` and a `oneOf`/`anyOf` with a `null` branch (3.1), and a `$ref` to a nullable schema (also
  wrapped in a single-entry `allOf`): `HashMap<String, Option<String>>`, `Vec<Option<T>>`, and `Vec<Option<<Enum>>>`
  for an inline enum. The nullability was ignored, so `{"a": null}` or `[null]` failed to decode. `None` serializes as
  `null`, and `validate()` skips it. A free-form value (`serde_json::Value`, which holds `null` itself) and the items
  of a query, path, header or cookie parameter or of a form field stay as they were. A union's array variant of
  nullable items is named `ArrayOfNullable<Items>`. Code that builds or reads such lists and maps wraps the items in
  `Some(..)` and handles `None`.
- An integer inline enum in a list or map (`type: array, items: {type: integer, enum: [1, 2, 3]}`, a map of one, at
  any depth) is a `#[repr(i64)]` enum through `serde_repr`, like one standing alone, so `[1]` and `{"a": 2}` decode;
  it was a string enum (`#[serde(rename = "1")]`), which a JSON number does not decode to. An integer enum of
  `format: int64` (component or inline) is one too; it was a string enum as well. The variant names do not change.
- An inline enum two or more lists or maps deep (`additionalProperties: {additionalProperties: {enum: [..]}}`, a list
  of such maps, a map of lists of lists, ...) is typed at every level, e.g. `HashMap<String, HashMap<String, <Enum>>>`;
  it was typed one level deep only (`HashMap<String, <Enum>>`), which the JSON does not decode to. `validate()` checks
  the size keywords of every list and map that holds it, and the field documentation lists them. A list of lists or
  maps of such an enum with `uniqueItems` is a `Vec` whose uniqueness `validate()` checks (a list of maps was a
  `HashSet`, which did not compile: a map is not `Hash`). The model docs show the field's Rust type for every inline
  enum (they showed `Inner` for nested ones), and the validation note of a list in a map reads "each item of a
  value". Code that used the field takes the nested type.
- `lib.rs` allows `clippy::type_complexity`, which such a type three levels deep trips. A client that keeps its own
  `lib.rs` adds `#![allow(clippy::type_complexity)]` if clippy reports it.

### On the wire

- A `format: int64` integer enum is sent as a number (`1000`, not `"1000"`), and its catch-all `Unknown` as
  `i64::MAX` instead of `"unknown"`. A server that parsed the quoted form needs checking. An open integer enum that
  lists `9223372036854775807` (`i64::MAX`) itself fails generation with a message naming the schema. A `type: number`
  enum stays a string enum (a known gap).

## 0.21.0 (breaking)

The release of the [mapping decisions](decisions.md): what step 2 of the
[mapping roadmap](#the-mapping-roadmap-done-in-021) decided, implemented as its step 3. The [migration guide](guides/migration.md) has every change with
the code before and after, and the steps for a client repository.

### Configuration

- The 11 baseline options are no longer options
  ([decision 12](decisions.md#12-option-defaults-are-stock-not-the-baseline)): `boxOnlyCycles`, `defaultOnlyWhereValid`,
  `enumFromStr`, `noStructDisplay`, `integersAsI64`, `qualifiedInlineNames`, `modelUnions`, `unionDispatch`,
  `openEnums`, `schemaDefaultDocs` and `nullableUnionFields`. Their `true` rendering is always applied, and setting one,
  to any value, fails generation as not configurable. Their `false` renderings (the stock unions, boxing every
  reference, `Default` everywhere, `i32` integers, the stock inline names, closed response enums, ...) are gone. A
  client that set all 11 to `true` removes them from its configuration; its output does not change. A client that left
  any of them off gets the mapping's rendering.
- The error is always boxed (decision 4, follow-up): `Error::ResponseError` holds `Box<ResponseContent<T>>`, since
  with the headers an unboxed error is over clippy's `result_large_err` limit in every function. `boxResponseError`
  is no longer an option: setting it, to any value, fails generation as not configurable. openai-client-base removes
  `"boxResponseError": true` from its configuration; its output does not change. langfuse-client-base, which did not
  set it, gets the boxed error: code that builds `Error::ResponseError(content)` wraps it (`Box::new(content)` or
  `content.into()`); code that matches `Error::ResponseError(response)` and reads its fields is unchanged (the `Box`
  derefs), but one that moves the `ResponseContent` out gets a `Box` (`*response`).
- An unknown option fails generation ([decision 10](decisions.md#10-unknown-generator-options-are-ignored)): a key
  of `--additional-properties` or of a `-c` file that is neither a timvw-rust option, nor one of openapi-generator's
  general options, nor a key openapi-generator sets itself, was ignored and now fails with every unknown key and, for
  each, the closest option (`did you mean 'bonBuilders'?`). A client whose configuration only holds options sees no
  change; one with a misspelt or stale key removes or corrects it.

### Function signatures and models

- A request body the function only serializes is borrowed ([decision 2](decisions.md#2-request-bodies-by-reference)):
  `create_item(configuration, item: models::Item)` becomes `item: &models::Item` (a union body too, an array body
  `&[T]`, a map or `serde_json::Value` body a reference, an optional or nullable one `Option<&T>`), in every method of
  an operation, the `contentTypeMethods` and `typedEventStreams` methods and webhooks included. Numbers, booleans, dates
  and date-times (`Copy`), strings (`&str`), multipart parts, form fields and files (`PathBuf`) are unchanged. A body
  whose type is `String` (a string enum without `typedEnumParameters`, `format: byte`) is now `&str`. A caller passes
  `&request` instead of `request` (`.create_item(&request)`, `.maybe_create_item(Some(&request))`) and keeps its value;
  the bytes sent do not change.
- A `format: uuid` parameter is `uuid::Uuid` ([decision 6](decisions.md#6-uuid-parameters-are-str)): a path, query
  or header parameter or form field took `&str` (an array already took `Vec<uuid::Uuid>`) and now takes `uuid::Uuid`
  by value (`Option<uuid::Uuid>` when optional), as a model property does. It is sent hyphenated, as before. A client
  passes a `uuid::Uuid` (`Uuid::parse_str(s)?`) instead of a string. Arrays of uuids in a path or header, which did
  not compile, now join their items. A uuid or chrono type only in a response (or only in an array parameter) now
  makes the crate depend on `uuid` or `chrono`; such a crate did not compile.
- A map whose values are an inline enum (`additionalProperties: {type: string, enum: [..]}`) is
  `HashMap<String, <Enum>>` (a map of lists of it `HashMap<String, Vec<<Enum>>>`, a list of such maps
  `Vec<HashMap<String, <Enum>>>`); it was the enum itself (or a list of it), which the JSON does not decode to. The
  field's type changes,
  and `validate()` now checks its `minProperties`/`maxProperties` (its enum values have nothing to check).
- A discriminated union whose branches share one `enum` of every tag value (`kind: [cat, dog]` on both `Cat` and
  `Dog`) dispatches each value to the branch the `mapping` names (`cat` decodes `Cat`, `dog` decodes `Dog`), instead
  of trying both in order for either value: a branch's own tag values select it unless the mapping gives them to
  another branch. The unused `decode` helper of `src/models/union_dispatch.rs` is now left
  out when only `first_of` is used (clippy `dead_code`).

### Errors

- The error variant comes from the status, not the body's shape
  ([decision 5](decisions.md#5-error-variant-chosen-by-body-shape-not-status)): `entity` holds the variant of the
  response with the status's exact code, else of its range (`4XX`), else `DefaultResponse`, with the body decoded as
  that response's type; a body that does not decode as it is `UnknownValue`. Before, the body went into the first
  variant whose type accepted it, so a 404 with the 400's type came back as `Status400`. The enum's type and variants
  do not change, so nothing stops compiling; a client that matched on a `Status…` variant now gets the one of the
  status, and one that relied on a body of another response's type decoding (a 500 body in `Status400`) gets
  `UnknownValue`.
- An error has the response's headers ([decision 4](decisions.md#4-response-headers-cannot-be-read)):
  `ResponseContent` gets `headers: reqwest::header::HeaderMap`, filled on every error status (also of event-stream and
  `contentTypeMethods` methods), so `retry-after`, `x-request-id` and rate-limit headers can be read. Code that
  builds a `ResponseContent` with a struct literal adds `headers` (e.g. `reqwest::header::HeaderMap::new()`). With
  `supportMultipleResponses`, the success `ResponseContent` has the headers too. `{:?}` of an error now prints every
  response header, which can include `set-cookie` or tokens: a client that logs errors with `{:?}` may want to log
  `Display` (only the status) or redact; `Display` is unchanged.
- A `text/plain` error response holds its body as it is: a `string` error response (or `default`) whose media types
  are text and none JSON was decoded as JSON, so a plain-text body (`bad input`) gave no entity; it now gives
  `Status400("bad input")` (`DefaultResponse(..)` for the default), as decision 5 picks the variant by status (also in
  the `_response` function of `responseFunctions`). A client that read such an error from `content` can match the
  variant.

### On the wire

- `date-time` parameters are sent in RFC 3339
  ([decision 11](decisions.md#11-date-time-parameters-are-sent-in-display-form)): with `useChrono` (the default), a `date-time`
  path, query or header parameter or form field (urlencoded body, multipart text part), or each item of an array of
  them, was written with chrono's `Display` (`2026-01-02 03:04:05 +01:00`) and is now written with `to_rfc3339()`
  (`2026-01-02T03:04:05+01:00`), URL-encoded in the path and the query. A `date` stays `YYYY-MM-DD`. An array of `date`
  or `date-time` in a path or header, which did not compile, now joins its items. Signatures do not change; a client
  that built such a request by hand to get RFC 3339 can call the generated function instead.
- Cookie parameters are sent ([decision 3](decisions.md#3-cookie-parameters-are-not-sent)): the argument was
  accepted and never used. The cookie parameters that are set now go out in one `Cookie` header (`a=1; b=2`), each
  value percent-encoded where it is not an RFC 6265 cookie-octet, an exploded array as a pair per item. An api key
  with `in: cookie`, which was not sent either, joins the same header. A map cookie or header parameter
  (`additionalProperties`), which did not compile, is sent as its JSON. Signatures do not change. The generated header
  replaces a client default `Cookie` header on operations that send cookies; a middleware that adds cookies must merge
  into the existing header rather than append a second one.
- Parameter serialization fixes (pre-existing bugs found in reviews):
  - A query parameter the spec declares `style: deepObject` (an object or a `$ref` to one) keeps its type and is
    sent as `name[field]=value`; it was turned into `&str` and then dropped, or, with `resetQueryParameterStyle`,
    sent as one `name=<text>` string (openai-client-base's vault `metadata`).
  - A model parameter listed in `deepObjectQueryParameters` is sent as `name[field]=value`; it went with flat
    `field=value` keys (openai-client-base's audit log `effective_at`). A required listed one is sent in `deepObject`
    style too (it went as its JSON).
  - `pipeDelimited` and `spaceDelimited` query arrays are joined with `|` and a space (they were joined with `,`),
    or repeated with `explode: true`.
  - An array of arrays (or of maps) in the query is sent as each item's JSON; it did not compile.
  - Path arrays URL-encode each item, and a path value encodes a space as `%20` (it was `+`); path and header arrays
    of integers, uuids, enums and structs compile and join their items' text (structs their JSON). A single enum,
    struct or map path value is URL-encoded too (a struct or map as its JSON).
  - An urlencoded form body is a list of pairs in the spec's order (it was a `HashMap`): an array field is a pair
    per item (`style: form, explode: true`) unless the `encoding` says `explode: false` (joined with `,`, or `|` and a
    space for a `pipeDelimited` or `spaceDelimited` encoding), and a required nullable
    field left `None` is sent empty (it did not compile).
  - A JSON body that is an array of uuids is named `uuid` (it was `uuid_colon_colon_uuid`).
  - A model cycle through an inline union is boxed (E0072).
  - The generated parameter code passes `clippy -D warnings`: no `into_iter()` on a reference, no redundant
    closure.
  A client passing a value to a declared `deepObject` parameter now passes the typed value instead of a string; a
  server reading form arrays as one `,`-joined field reads repeated fields instead.

### Fixes

- A query parameter whose type is a `oneOf` union (openai-client-base's vault `status`, `VaultStatusFilterParam`)
  goes out as the union's `Display`: a string variant unquoted (`status=active`, it was `status=%22active%22`),
  numbers and booleans as text, other variants as their JSON, as a path, header or cookie parameter already did.
  A union's `Display` writes a uuid variant hyphenated, a date `YYYY-MM-DD` and a date-time in RFC 3339 (they were
  JSON-quoted, and a date-time was chrono's `Display`). A required query, header or cookie parameter of a nullable
  union takes an `Option` (it was the union itself).
- A `uuid`, `date` or `date-time` type only in a union variant makes the crate depend on `uuid` or `chrono`; such a
  crate did not compile.
- Two properties of a model that become the same Rust field (`foo-bar` and `foo_bar`) fail generation with both names:
  `timvw-rust: model Thing: properties 'foo-bar' and 'foo_bar' both become the Rust field foo_bar; rename one in the
  spec or map one with --name-mappings`. Before, the crate did not compile (E0124).
- Generation logs only what a user can act on: identifier renames (`[Done]` as
  `LeftSquareBracketDoneRightSquareBracket`, `application/json` as `ApplicationSlashJson`) log at debug, and the
  fields declared on a union that a variant does not carry are one warning with their count (each at debug).
  openai-client-base's generation log goes from 5331 to 71 warnings and langfuse-client-base's from 1472 to 4; most
  of what remains is openapi-generator's own.

### New

- Every model implements a generated `Validate` trait ([decision 9](decisions.md#9-validation-keywords-are-not-checked),
  with [decision 8](decisions.md#8-uniqueitems-is-a-vec)): `validate()` checks `minLength`, `maxLength`, `pattern`,
  `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `uniqueItems` (by
  equality; arrays stay `Vec`), `minProperties` and `maxProperties`, recursively, and returns every violation:
  `models::validation::ValidationErrors`, a non-empty list of `ValidationError` (path, rule, offending value) in field
  order, nested values depth-first, map entries by rendered key, with `len()`, `iter()`, `into_vec()`, `IntoIterator`
  and a `Display` of one line per error. A hand-written impl implements `validate_into(path, errors)`. Nothing generated
  calls it, and `Error` is unchanged. The crate gains `src/models/validation.rs` (declared in `models/mod.rs`, so a
  client's own `lib.rs` needs no change), an `impl crate::models::validation::Validate` per model, and a `regex`
  dependency when the spec has a `pattern`; every constrained field's documentation lists its constraints. A client that
  wants validation calls `validate()` (with `use <crate>::models::validation::Validate;`); one that does not want the
  code sets `validateMethods=false`. A client that keeps its own `Cargo.toml` (openai-client-base) adds `regex = "1"`
  when its spec has a `pattern`. The generator's own warnings (a skipped pattern, a union field that is not rendered,
  ...) now show in the openapi-generator CLI and Docker image, which only print `org.openapitools` loggers; renames that
  are expected (a keyword as `r#type`, a Rust type the base generator uses as a variable name) log at debug instead of
  warn.
- `responseFunctions` (new option, off by default;
  [decision 1](decisions.md#1-response-functions-returning-apiresponset)): every operation whose success is a JSON body, text or
  nothing also gets `<operation>_response`, which sends the same request and fails with the same typed error but returns
  `apis::ApiResponse<T>`: the `status`, the `headers` and the undecoded body, with `json()` (the generated type),
  `json_as::<U>()` (a type of the caller's, owned), `json_borrowed::<U>()` (borrowing from the body) and `text()`.
  Binary responses, event streams and webhooks get none. A twin whose name another operation of the module has fails
  generation. Without the option nothing changes; see the [guide](guides/response-functions.md).

## What the generator renders differently from `-g rust`

For a side-by-side view of stock `-g rust`, timvw-rust and progenitor on one spec (generated types, what each
decodes, clippy, operations), see [docs/comparison](comparison/README.md).

| Rule | Replaces (langfuse-client-base) |
| --- | --- |
| `#[derive(..., bon::Builder)]` on every model struct, `#[bon::builder]` on every API function, `bon = "^3"` in `Cargo.toml` (`bonBuilders`, default on) | `add_bon_builders.py`, `patch_generated.rs.sh` |
| `src/lib.rs` starts with `#![doc = include_str!("../README.md")]` | lib.rs injection in `generate-openapi-client.sh` |
| Bare URLs in `///` doc comments are wrapped in `<...>` (rustdoc's `bare_urls` lint); markdown docs are untouched | `patch_generated.rs.sh` |
| `parse_deep_object` returns `(prefix, value)` for non-object values instead of panicking | `patch_generated.rs.sh` |
| `type: integer` with `format: float`/`double` is read as `type: number` (logged) | `normalize_openapi_schema.py` |
| `titleNaming=false`: schema titles never name, merge or replace types. openapi-generator 7.2x merges titled component schemas of the same shape into one model, swaps an inline schema for a titled component that matches it, and names inline array items after the array's title (`ArrayOfItemsInner5`); with the option off, the generator removes component and array titles before running the inline-model resolver (which it therefore runs itself), so names come from schema keys and property paths as on 7.15. Default `true` (stock behaviour). | the openapi-generator 7.25 upgrade of openai-client-base (95 public types kept) |
| An optional multipart text part whose schema is a referenced string enum carries the enum's wire value (`param_value.to_string()`); stock 7.25 JSON-encodes every non-primitive part, so `verbose_json` arrived as `"verbose_json"`. Objects still travel as JSON. | the openapi-generator 7.25 upgrade of openai-client-base |
| A `oneOf` whose branches render to the same variant (two primitive branches with the same `title` give two `Text(String)`) kept one variant and logged the drop; since unions always render from the model, the enum branch is a model of its own and both variants stay. | `fix_generator_artifacts.py` (openai-client-base) |
| An `anyOf` with no typed branch (`anyOf: [{}, {type: null}]`) is `serde_json::Value`; the stock generator references a model named `AnyOfLessThanGreaterThan` that it never writes. | `fix_generator_artifacts.py` (openai-client-base) |
| A required nullable model field is built with `name.map(Box::new)` in `new()`; stock renders `if let Some(x) = name {Some(Box::new(x))} else {None}` (clippy `manual_map`). | `fix_generated_code.py` (openai-client-base) |
| Spec rules, applied before inline schemas are named: `default` and `propertyNames` are removed from component schemas; a `$ref` keeps only the `$ref`; a `oneOf`/`anyOf` whose branches only state `required` is dropped; an untitled, non-reference branch gets the title its variant is named after (`Text`, `Integer`, `Number`, `Boolean`, `ArrayOf<Item>s`, `Object<i>`); an inline `oneOf`/`anyOf` of a property whose branches are all inline, none null and at least one array or object is hoisted into a component `<Schema><Property>` (the stock generator fails on the flattened composed model); a top-level union branch referencing a plain string component is inlined; schema names with hyphens are normalized (`Thing-2` → `Thing2`); an inline object title that would name an existing component's model is renamed `<Schema><Property>` (stock writes both to one file). | `patch_spec_rust_compat.py`, `fix_model_fields.py`, `prompt_cache_title_disambiguation.py` (openai-client-base) |
| `webhookModule=<Tag>`: webhook operations are tagged `<Tag>` and generated into their own API module, declared in `src/apis/mod.rs`; a path operation already carrying the tag fails generation. `webhookModuleReexport=true`: `default_api` re-exports that module (stock writes webhooks into `default_api`, where a webhook replaces the untagged path operations; without the option `timvw-rust` now writes them there next to the path operations). | `route_webhook_apis.py`, `preserve_webhook_api.py` (openai-client-base) |
| `stringIdSchemas`: component schemas rendered as `String`. `stringIdProperties`: property names (`name` or `name=fallback_description`) rendered as `String` wherever they reference one of those schemas or are a union, directly or inherited through `allOf`. `stringProperties`: `Schema.property` entries rendered as a bare `String`. `jsonValueSchemas` (component schemas rendered as `serde_json::Value`) was removed: unions render as typed enums (`modelUnions`, `unionDispatch`), and a config that still sets it fails. | `fix_model_fields.py`, `simplified_schemas.py`, `patch_spec_rust_compat.py` (openai-client-base) |
| Object-typed query parameters (inline or a reference to an object schema) are sent as strings, except those listed in `deepObjectQueryParameters` (`<path>?<name>`), which are sent in deepObject style. `resetQueryParameterStyle=true` gives the other query parameters the default style (`form`, exploded), so arrays go as repeated parameters whatever the spec says (openai-client-base's current wire format). | `patch_spec_rust_compat.py` (openai-client-base) |
| Imports only where used: a model file has `use crate::models;` only when it refers to another model (`x-rust-uses-models`, with `modelUnions`; without it every model keeps the import), and an API module imports `ContentType` and `serde::de::Error as _` only when an operation decodes a response or streams events, and `TokioFile`/`FramedRead` only when an operation streams a file body (or a multipart file without `multipartHelper`). Decided in Java (`Imports`), printed by the templates. `legacyModelRewrites` was removed in 0.17.0: the text rewrites it ran were no-ops under the Milestone 3 options except this import pruning and a `serde_json::Value` retype of two `content` fields; a config that still sets it fails. | `fix_unused_imports.py` and the rest of `legacyModelRewrites` (openai-client-base) |
| `multipartHelper=true`: multipart bodies go through a generated `src/apis/multipart_helper.rs` (declared in `apis/mod.rs`, imported where used). Files are read into a part named after the file; an optional array (form/explode, the default) sends one part per item and an optional object one JSON part; an `encoding` `contentType` is applied to scalar and object parts. Other parameters keep the stock rendering. `fileProperties=<Schema.property,..>`: those properties become files (`type: string, format: binary`). A multipart model parameter's type is qualified once (stock renders `models::models::X`). With `modelUnions`, a parameter whose union has file variants matches on the union: a file goes through the helper like a file parameter, an array of files sends one part per file (named `<property>[]` where the spec's description documents that name in backticks, as `encoding` cannot say so, otherwise `<property>`), and any other variant is a schema value (a string plain text, an object a JSON part). A variant holding files in any other shape fails generation. | `patch_multipart.sh`, `fix_file_upload_todos.py`, `fix_multipart_serialization.py`, the `models::models::` edit of `patch_generated.rs.sh` (openai-client-base) |
| `boxOnlyCycles=true`: a model reference is `Box<T>` only when its target is in the same strongly connected component of the model graph as the model holding it, so every cycle goes through a box and nothing else does. Struct fields (required or `Option`) and enum variant payloads are edges; `Vec` and map items are not, and are never boxed. Without the option every model reference is boxed, as in stock `-g rust`. | nothing: a new rendering, which changes the public API (openai-client-base 0.18.0) |
| `defaultOnlyWhereValid=true`: a `Default` value must be one the API would accept. A struct derives `Default` only when it has no required field; a required nullable field counts as required. An all-optional struct keeps it whatever its field types, since `Option<T>` does not need `T: Default`. No enum implements `Default`: not value enums (the stock impl picks the first variant, arbitrarily) and not unions. Schema defaults stay ignored. The decision comes from the struct's own required fields (`x-rust-derive-default`), not from bare type names, which made the old text analysis strip the derive from every struct with a local field named like a non-`Default` type elsewhere. Without the option `Default` is rendered as before. `tools/check-default-rule.py` holds every `Default` of a generated crate against the rule. | `fix_default_issues.py` and the `Default` analysis in `fix_generated_code.py` (their ports), and the name collision they caused. A new rendering, which changes the public API |
| `enumFromStr=true`: every closed enum (all variants unit variants, not untagged or internally tagged, so no union) implements `FromStr` and `TryFrom<&str>`, `TryFrom<&String>` and `TryFrom<String>`, accepting exactly what its `Display` prints and rejecting everything else with `models::ParseEnumError`, one error type written once to `src/models/parse_enum_error.rs`. This covers string and integer enums and property enums inside a struct's file: the impls are added after rendering, from the final text. A property enum has no `Display` of its own, so it gets one that prints its serde names. A schema named `ParseEnumError` fails generation. | nothing: an additive API change |
| `noStructDisplay=true`: structs have no JSON `Display` (none does since 0.17.0: only the removed `legacyModelRewrites` added one, so without this option API code that calls `to_string()` on a struct parameter, as stock does, does not compile). API code that relied on it serializes explicitly with `serde_json::to_string`: path, query and header parameters and form and multipart text parts of struct type, and arrays of structs in the query, a form or a multipart part. The bytes on the wire are the same, and a serialization failure is now `Error::Serde` instead of a panic. Enums keep their `Display`, unions included. Generation fails if a rewrite turned such a parameter's struct into a union, whose `Display` is not its JSON. | nothing: removes `to_string()` on structs from the public API |
| `integersAsI64=true`: an integer is `i64` unless the spec says `format: int32`, wherever it appears: model fields, `Vec` and map items, parameters, multipart fields, responses, `new()` parameters, builders and union variants. Formats other than `int32` (`int64`, `unixtime`, absent, unknown, and on openapi-generator 7.27 also `int8`, `int16` and `uint8` to `uint64`) give `i64`. Spec bounds never pick a type, and nothing is inferred as unsigned or `NonZero`. `number` is untouched. Integer-valued enums keep `#[repr(i64)]`. Without the option integers render as in stock `-g rust`: an integer without a format, or with one other than `int64`, is `i32` (7.27 maps `int8`/`int16` to `i8`/`i16` and `uint8` to `uint64` to `u8` to `u64`). | nothing: a new rendering, which changes the public API |
| `qualifiedInlineNames=true`: an inline schema that becomes a model keeps its title as its name only when that title is unique: its Rust name matches no component and no other model that will be generated, and every inline schema with that name has the same shape (those share one model). Otherwise all of them, like untitled schemas, are named after where they stand: property `p` of `P` is `P_p` (Rust `PP`), array items `P_inner`, map values `P_value`, a `oneOf`/`anyOf` branch `P_<title>` or, untitled, `P_oneOf`/`P_anyOf` (branches of one union that would share a name get their position), `not` is `P_not`, and an operation's body, parameter or response is `<op>_request`, `<op>_<param>_parameter`, `<op>_<code>_response` (with the media type when several in one body need a model). `P` is the name of the enclosing schema, however it got it. The `Object<i>` titles the generator gives untitled branches never name a model. The outcome does not depend on the order of the spec. Generation then fails, naming both schemas and locations, when two structurally different schemas would produce the same Rust model or file; names are compared after Rust normalization, so `Static_Chunking_Strategy` and `StaticChunkingStrategy` are the same model. Schemas that differ only in annotations (title, description, examples, external docs, `deprecated`, `x-*`), or in the names of references to equal schemas, may share a model. Stock numbers an inline schema whose title is taken (`Object0_17`), lets a schema nested in one with the same title overwrite it (which then references itself), and writes a title that normalizes to a component's name over that component's file. Default `false`. With the option on, the `<Schema><Property>` rename of inline object titles above no longer runs: nothing needs it. | nothing: a new rendering, which renames types of the public API |
| `modelUnions=true`: unions render from the model (`UnionRules`). Every `oneOf` and `anyOf`, with or without a discriminator, is a `#[serde(untagged)]` enum, and a model that is `allOf` one union gets that union's variants; a `type: null` branch is no variant, the union is an `Option` where it is nullable. A variant is named after its branch: discriminator mapping key, referenced schema (minus the union's name when the branch was inline), title, then type. A string enum branch becomes a model `<Union><Variant>Enum`. Unions have `Display` (a string, enum or union variant prints itself, anything else its JSON, so a text part of union type goes out as plain text), and with a string variant `new_text`, `new_<vec variant>`, `From<String>` and `From<&str>`. `Default` is rendered unless `defaultOnlyWhereValid` is on. Structs keep every field, tag included. The variants are ordered for untagged decoding, see [`schema.oneOf.variant-order`](mapping/schema.md#schemaoneofvariant-order). Without `qualifiedInlineNames`, an inline schema with the title of the schema it stands in gets a title of its own (`<title> object`, `<title> <property>`), or the resolver makes it refer to itself. `unionPlanFile=<output-relative path>`: the variants of every union and the schemas they refer to are written there as JSON; `tools/check-union-samples.py` uses it to decode one sample per branch of a generated crate. | `fix_untagged_unions.py` and the other scripts named, and the bugs of their name-based rewriting. A new rendering, which changes the public API |
| `unionDispatch=true`, with `modelUnions`: a union with a tag decodes the variant that tag selects, and serializes as before; see [`discriminator.propertyName`](mapping/discriminator.md#discriminatorpropertyname). Set without `modelUnions` it fails generation. | nothing: decoding that used to try every variant, and the error `data did not match any variant` |
| `openEnums=true`, with `modelUnions`: a value enum or tagged union that a response or webhook payload can hold accepts values the spec does not list; see [`schema.enum.open`](mapping/schema.md#schemaenumopen). Set without `modelUnions` it fails generation. | nothing: one new value failing the whole response |
| `boxResponseError=true` (always on since decision 4; no longer an option): `Error::ResponseError` holds `Box<ResponseContent<T>>` and every API function builds it with `Box::new` (clippy `result_large_err`). `apiLintAllows=<lints>`: API modules and `configuration.rs` start with `#![allow(<lints>)]`. `userAgentFromPackage=true`: the default user agent is `<packageName>/<crate version>` (`env!("CARGO_PKG_VERSION")`) instead of `OpenAPI-Generator/<spec version>/rust`. | `box_response_errors.py`, `fix_clippy_warnings.py`, the user-agent edit of `patch_generated.rs.sh` (openai-client-base) |
| Helpers nobody calls are left out: `src/models/union_dispatch.rs` without `first_of` and `Attempt` when no union tries several variants, `src/apis/multipart_helper.rs` without the functions no API module calls. Items marked `#[allow(dead_code)]` stay unless `pruneAllHelpers=true`. Both modules are `pub(crate)`. Always on; see [the comparison](comparison/README.md#renderings-after-the-comparison). | nothing: removes `dead_code` warnings |
| An enum without a description has no empty `///` above it (clippy `empty_docs`). Always on. | nothing: removes `empty_docs` warnings |
| `typedEnumParameters`, `nullableUnionFields`, `schemaDefaultDocs`, `deprecatedAttributes`: typed enum parameters, `null` for nullable union fields, schema defaults in the docs, `#[deprecated]`. Off by default; see [the comparison](comparison/README.md#renderings-after-the-comparison). | nothing: closes gaps the [generator comparison](comparison/README.md) found |
| `preprocessedSpecFile=<output-relative path>`: the spec as it stands after the rules above is written there as JSON, for scripts that still read it and for debugging. | the `target/specs/l2_rust_compatible.*` files the scripts produced |

Spec-level decisions stay in the client repos. Spec validation runs in the CLI before any generator
code, so a keyword the 3.0 validator rejects (Langfuse uses the 3.1 `const`) cannot be repaired here;
langfuse-client-base drops it while composing the generator input (`prepare_compatible_spec.py`, which
also adds the v3 compatibility layer). Any other invalid construct fails generation and is fixed upstream.

## From a subclass of `-g rust` to its own Rust layer

Up to 0.19.0 `TimvwRustCodegen` extended openapi-generator's `RustClientCodegen` and rendered the stock `rust`
templates, overriding some of them per openapi-generator minor version (`timvw-rust/og7.27.0/`, produced by
`tools/sync-templates.py` from the stock jar); every other template fell back to the stock one in the
openapi-generator jar, and a run in an openapi-generator without a template set failed.

After 0.19.0 the plugin owns its Rust side. It still builds on openapi-generator (`DefaultCodegen`, the parser,
`DefaultGenerator`, the CLI), but:

- what it used of `AbstractRustCodegen` and `RustClientCodegen` 7.27.0 (type mapping, identifier sanitizing and keyword
  escaping, the `oneOf` variant names, the model and operation post-processing, the supporting files, and the crate
  options `packageName`, `packageVersion`, `useChrono`, `useSerdePathToError`, `supportMultipleResponses` and
  `reqwestDefaultFeatures`, with their names and defaults) is ported into `RustCodegenBase`;
- every template is in `src/main/resources/timvw-rust/`, one set whatever the openapi-generator version, with the
  branches for the clients it never generates (hyper, hyper0x, reqwest-trait, blocking, without middleware, the
  single request parameter, token source, AWS v4 signatures, mockall) removed; `tools/sync-templates.py` is gone;
- the options of those clients stay rejected, `--library` other than `reqwest` is rejected, and an operation with
  `x-group-parameters` fails generation (with the single request parameter fixed off, stock rendered code for it that
  did not compile);
- a run in an openapi-generator minor version other than the one in the pom logs a warning instead of failing.

The output did not change: every spec in `test-specs/` and `src/test/resources/` under four option sets (none, the
baseline, the baseline with openai-client-base's and langfuse-client-base's extra options, and the crate options), and
both client repos, generate byte-identical with 0.19.0's image.

## The mapping roadmap (done in 0.21)

Once the client scripts were gone, a roadmap of three steps made the mapping a written definition the generator is
checked against. All three are done; the generator stayed a Java openapi-generator plugin throughout, and both clients
stayed supported.

1. **Document the mapping of the generator as it was**, without changing it: a rule per OpenAPI construct, with a
   stable ID (`discriminator.propertyName`), the Rust it renders, how it behaves on the wire, the options that change
   it, and the tests that show it ([docs/mapping/](mapping/README.md), checked by `MappingDocsTest`). Known gaps are
   rules too.
2. **Decide what to change**: compare each rule with stock `-g rust`, progenitor and others
   ([comparison](comparison/README.md)), and decide each proposed change, with its impact on the two clients
   ([decisions.md](decisions.md), [design notes](design/partial-decoding-and-ownership.md)).
3. **Make the generator conform**: implement each adopted decision with its rule and tests, released together as
   [0.21.0](#0210-breaking).

What the generator and the runtime do not do yet is in [limitations.md](limitations.md).
