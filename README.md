# WhatsApp Clone Backend — Full Pipeline Architecture Documentation

This document provides a comprehensive, end-to-end technical breakdown of every controller and endpoint in the WhatsApp Clone backend. It details every processing stage from the HTTP network request down to PostgreSQL database queries and disk operations, including data models, security filters, business validations, data transformations, and error handling paths.

---

## Architecture Overview & Cross-Cutting Layers

```
                                  [ Client Request ]
                                          │
                                          ▼
                         ┌─────────────────────────────────┐
                         │   SecurityFilterChain & CORS    │
                         └─────────────────────────────────┘
                                          │
                                          ▼
                         ┌─────────────────────────────────┐
                         │      JwtAuthenticationFilter    │
                         │ (Extracts Bearer & Sets Context)│
                         └─────────────────────────────────┘
                                          │
                                          ▼
                         ┌─────────────────────────────────┐
                         │   DispatcherServlet & Router    │
                         └─────────────────────────────────┘
                                          │
                                          ▼
                         ┌─────────────────────────────────┐
                         │     Controller Layer (REST)     │
                         │   (Validation & DTO Binding)    │
                         └─────────────────────────────────┘
                                          │
                                          ▼
                         ┌─────────────────────────────────┐
                         │      Service Layer (Logic)      │
                         │(@Transactional, SecurityContext)│
                         └─────────────────────────────────┘
                                          │
                                          ▼
                         ┌─────────────────────────────────┐
                         │   Repository Layer (Spring JPA) │
                         │ (EntityGraphs, JPQL, Lock Modes)│
                         └─────────────────────────────────┘
                                          │
                                          ▼
                         ┌─────────────────────────────────┐
                         │   PostgreSQL Database Engine    │
                         │   (Tables, Foreign Keys, Locks) │
                         └─────────────────────────────────┘
```

### 1. Global Security Pipeline
* **CORS Filter:** Configured in `SecurityConfig`, allows methods `GET, POST, PUT, PATCH, DELETE, OPTIONS` from `http://localhost:*` and `http://127.0.0.1:*`, with exposed `Location` headers and credentials enabled.
* **Authentication Interceptor:** `JwtAuthenticationFilter` intercepts incoming requests:
  1. Inspects the `Authorization` header for `Bearer <token>`.
  2. Extracts the subject (user email) using `JwtService`.
  3. Verifies token signature and expiration against user details via `CustomUserDetailsService`.
  4. Stores an authenticated `UsernamePasswordAuthenticationToken` in `SecurityContextHolder`.
* **Public Endpoints:** `/api/v1/auth/**` and `/uploads/**` bypass JWT authentication (`permitAll()`). All other endpoints require an authenticated user.
* **Global Exception Handler:** Handled by `GlobalExceptionHandler` (`@RestControllerAdvice`), transforming validation exceptions, duplicate keys, access rejections, and not-found states into a standardized `ErrorResponse(timestamp, status, error, path)`.

---

# 1. AuthController (`/api/v1/auth`)

The `AuthController` manages user registration, credential authentication, session tokens, and sign-out.

---

## 1.1 Endpoint: User Registration

* **HTTP Method & Route:** `POST /api/v1/auth/register`
* **Content-Type:** `multipart/form-data`
* **Security:** Public (No token required)

### Pipeline Flowchart
```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Controller as AuthController
    participant Service as AuthServiceImpl
    participant Normalizer as IdentifierNormalizer
    participant Storage as FileStorageService
    participant Repo as UserRepository
    participant DB as PostgreSQL (users)

    Client->>Controller: POST /api/v1/auth/register (multipart/form-data)
    Controller->>Controller: Validate @Valid @ModelAttribute RegisterRequest
    Controller->>Service: register(request)
    Service->>Normalizer: email(rawEmail), phone(rawPhone)
    Normalizer-->>Service: normalizedEmail, normalizedPhone
    Service->>Repo: findByEmail(email) / findByPhone(phone)
    Repo->>DB: SELECT * FROM users WHERE email = ? / phone = ?
    DB-->>Repo: null / empty
    Service->>Storage: storeProfileImage(file)
    Storage-->>Service: storedFileName (UUID.ext)
    Service->>Service: BCryptPasswordEncoder.encode(rawPassword)
    Service->>Repo: saveAndFlush(user)
    Repo->>DB: INSERT INTO users (id, name, email, phone, password_hash, profile_photo, created_at, updated_at) VALUES (...)
    DB-->>Repo: Saved entity with UUID
    Service-->>Controller: UserResponse DTO
    Controller-->>Client: 201 Created + Location: /api/v1/users/{id} + UserResponse Body
```

### Detailed Pipeline Stages

#### Stage 1: Request Reception & Validation
* **Data Transferred:** Form parameters:
  * `name`: string (length 2-50, `@NotBlank`)
  * `email`: string (`@Email`, `@NotBlank`)
  * `phone`: string (E.164 pattern `^\+[1-9][0-9\s-]{6,14}$`, `@NotBlank`)
  * `password`: string (min 8 chars, at least 1 digit and 1 letter)
  * `photo`: `MultipartFile` (optional, max 2MB)
* **Execution:** Spring's `StandardServletMultipartResolver` parses the multipart request. Model attributes bind into `RegisterRequest`. If validation fails, `BindException` triggers `GlobalExceptionHandler.validation()`, returning HTTP 400 with a map of field error messages.

#### Stage 2: Business Logic & Pre-checks (`AuthServiceImpl.register`)
* **Data Transferred:** `RegisterRequest` object.
* **Execution:**
  1. `IdentifierNormalizer.email()` trims whitespace and lowercases the email.
  2. `IdentifierNormalizer.phone()` strips non-digit characters except the leading `+`.
  3. Pre-check queries: calls `UserRepository.findByEmail()` and `UserRepository.findByPhone()`.
  4. If either exists, throws `DuplicateResourceException` (HTTP 409 Conflict).

#### Stage 3: File Storage (`FileStorageService.storeProfileImage`)
* **Data Transferred:** `MultipartFile photo`.
* **Execution:**
  1. Validates non-empty file, MIME type (`image/jpeg`, `image/png`, `image/webp`), and file size (≤ 2MB).
  2. Generates a secure random file name (`UUID.randomUUID() + extension`).
  3. Writes the file to the `./uploads` directory on disk.
  4. Returns the stored relative file name. If an error occurs later in the transaction, compensation logic explicitly deletes the written file from disk.

#### Stage 4: Password Hashing & Entity Persistence
* **Data Transferred:** Password string and entity fields.
* **Execution:**
  1. Password hashed using BCrypt (`BCryptPasswordEncoder` with salt).
  2. Instantiates `User` entity, populating `name`, `email`, `phone`, `passwordHash`, and `profilePhoto`.
  3. Calls `UserRepository.saveAndFlush(user)`.
* **Database Query Executed:**
  ```sql
  INSERT INTO users (id, name, email, phone, password_hash, profile_photo, status_text, created_at, updated_at)
  VALUES (gen_random_uuid(), 'John Doe', 'john@example.com', '+1234567890', '$2a$10$...', 'abc-123.jpg', NULL, NOW(), NOW());
  ```

#### Stage 5: Response Serialization
* **Data Transferred:** `User` entity mapped via `UserMapper.toResponse()` to `UserResponse`:
  ```json
  {
    "id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
    "name": "John Doe",
    "phone": "+1234567890",
    "email": "john@example.com",
    "profilePhoto": "abc-123.jpg",
    "statusText": null,
    "createdAt": "2026-10-31T15:00:00Z",
    "lastSeenAt": null
  }
  ```
* **HTTP Status:** `201 Created` with header `Location: /api/v1/users/3fa85f64-5717-4562-b3fc-2c963f66afa6`.

---

## 1.2 Endpoint: User Login

* **HTTP Method & Route:** `POST /api/v1/auth/login`
* **Content-Type:** `application/json`
* **Security:** Public (No token required)

### Pipeline Flowchart
```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Controller as AuthController
    participant Service as AuthServiceImpl
    participant UserRepo as UserRepository
    participant DeviceRepo as DeviceRepository
    participant SessionRepo as UserSessionRepository
    participant DB as PostgreSQL

    Client->>Controller: POST /api/v1/auth/login (LoginRequest JSON)
    Controller->>Service: login(request)
    Service->>UserRepo: findByEmail(identifier) OR findByPhone(identifier)
    UserRepo->>DB: SELECT * FROM users WHERE email = ? (or phone = ?)
    DB-->>UserRepo: User entity
    Service->>Service: passwordEncoder.matches(rawPassword, passwordHash)
    alt Password Invalid
        Service-->>Controller: throw InvalidCredentialsException
        Controller-->>Client: 401 Unauthorized
    end
    Service->>DeviceRepo: resolveDevice (find or create new Device)
    DeviceRepo->>DB: INSERT / UPDATE devices ...
    DB-->>DeviceRepo: Saved Device
    Service->>Service: Generate 64-byte RefreshToken & SHA-256 hash
    Service->>Service: Generate JWT Access Token
    Service->>SessionRepo: save(UserSession)
    SessionRepo->>DB: INSERT INTO user_sessions (id, user_id, device_id, refresh_token_hash, expires_at, created_at)
    DB-->>SessionRepo: Saved Session
    Service-->>Controller: AuthResponse DTO
    Controller-->>Client: 200 OK + AuthResponse JSON
```

### Detailed Pipeline Stages

#### Stage 1: Request Reception & Validation
* **Data Transferred:** `LoginRequest`:
  * `identifier`: string (email or phone, `@NotBlank`)
  * `password`: string (`@NotBlank`)
  * `deviceId`: UUID (optional)
  * `deviceName`: string (max 100 chars, optional)
  * `platform`: string (max 30 chars, optional)
  * `pushToken`: string (max 2048 chars, optional)
* **Execution:** Jackson deserializes the JSON body. `@Valid` executes validation. If invalid, returns HTTP 400.

#### Stage 2: User Lookup & Password Verification
* **Data Transferred:** `identifier` and `password`.
* **Execution:**
  1. `IdentifierNormalizer.isEmail()` determines if identifier contains `@`.
  2. Queries `UserRepository.findByEmail()` or `UserRepository.findByPhone()`.
  3. If user is absent: throws `InvalidCredentialsException` (HTTP 401 Unauthorized).
  4. Calls `BCryptPasswordEncoder.matches(rawPassword, user.getPasswordHash())`. If false, throws `InvalidCredentialsException`.

#### Stage 3: Device Resolution & Activity Update
* **Data Transferred:** Device parameters + `User`.
* **Execution:**
  1. If `deviceId` is provided, executes `DeviceRepository.findByIdAndUserId(deviceId, userId)`.
  2. If `deviceId` is null or not found, creates a new `Device` entity.
  3. Updates `deviceName`, `platform`, `pushToken`, and sets `lastActiveAt = OffsetDateTime.now(UTC)`.
  4. Updates `user.setLastSeenAt(OffsetDateTime.now(UTC))`.
  5. Persists device via `DeviceRepository.save(device)`.
* **Database Queries:**
  ```sql
  -- Device lookup / upsert
  SELECT d.* FROM devices d WHERE d.id = ? AND d.user_id = ?;
  INSERT INTO devices (id, user_id, device_name, platform, push_token, last_active_at, created_at)
  VALUES (?, ?, ?, ?, ?, NOW(), NOW());
  UPDATE users SET last_seen_at = NOW(), updated_at = NOW() WHERE id = ?;
  ```

#### Stage 4: Session Creation & Token Issuance
* **Data Transferred:** Generated tokens.
* **Execution:**
  1. **Refresh Token Generation:** 64 cryptographically secure random bytes generated via `SecureRandom`, Base64 URL-safe encoded without padding.
  2. **Token Hashing:** Refresh token is hashed with `SHA-256` and Base64 encoded.
  3. **UserSession Entity:** Instantiated with `user`, `device`, `refreshTokenHash`, and `expiresAt` (now + `jwt.refresh-expiration-ms`, defaults to 30 days).
  4. Saved via `UserSessionRepository.save(session)`.
  5. **JWT Generation:** `JwtService.generateToken(user)` signs a JWT using HMAC-SHA256 (`jwt.secret`), with claims: subject = user email, `userId` = user UUID, issuedAt = now, expiration = now + `jwt.expiration-ms` (defaults to 24 hours).
* **Database Query:**
  ```sql
  INSERT INTO user_sessions (id, user_id, device_id, refresh_token_hash, expires_at, revoked_at, created_at)
  VALUES (?, ?, ?, 'sha256-hash...', NOW() + INTERVAL '30 days', NULL, NOW());
  ```

#### Stage 5: Response Serialization
* **Transferred Output (`AuthResponse`):**
  ```json
  {
    "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "refreshToken": "4_vN9Pz_...",
    "tokenType": "Bearer",
    "expiresIn": 86400,
    "refreshExpiresIn": 2592000,
    "deviceId": "51a4b497-2fa5-44f3-b6d8-...",
    "user": {
      "id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
      "name": "John Doe",
      "phone": "+1234567890",
      "email": "john@example.com",
      "profilePhoto": "abc-123.jpg",
      "statusText": null,
      "createdAt": "2026-10-31T15:00:00Z",
      "lastSeenAt": "2026-10-31T15:05:00Z"
    }
  }
  ```

---

## 1.3 Endpoint: Refresh Token

* **HTTP Method & Route:** `POST /api/v1/auth/refresh`
* **Content-Type:** `application/json`
* **Security:** Public (Authenticated via refresh token body)

### Pipeline Flowchart
```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Controller as AuthController
    participant Service as AuthServiceImpl
    participant SessionRepo as UserSessionRepository
    participant DB as PostgreSQL (user_sessions)

    Client->>Controller: POST /api/v1/auth/refresh { "refreshToken": "..." }
    Controller->>Service: refresh(request)
    Service->>Service: Hash refreshToken with SHA-256
    Service->>SessionRepo: findByRefreshTokenHash(hash) [PESSIMISTIC_WRITE lock]
    SessionRepo->>DB: SELECT * FROM user_sessions WHERE refresh_token_hash = ? FOR UPDATE
    DB-->>SessionRepo: oldSession record
    alt Expired or Revoked (revoked_at != null OR expires_at <= NOW)
        Service-->>Controller: throw InvalidRefreshTokenException
        Controller-->>Client: 401 Unauthorized
    end
    Service->>SessionRepo: oldSession.setRevokedAt(NOW)
    Service->>Service: Generate new refreshToken & SHA-256 hash
    Service->>Service: Generate new JWT Access Token
    Service->>SessionRepo: save(newSession)
    SessionRepo->>DB: UPDATE user_sessions SET revoked_at = NOW WHERE id = oldSession.id
    SessionRepo->>DB: INSERT INTO user_sessions (newSession)
    Service-->>Controller: AuthResponse DTO
    Controller-->>Client: 200 OK + AuthResponse JSON
```

### Detailed Pipeline Stages
1. **Input:** `RefreshTokenRequest(refreshToken)` validated for `@NotBlank`.
2. **SHA-256 Hashing:** Raw refresh token is hashed with SHA-256.
3. **Pessimistic Locking:** `UserSessionRepository.findByRefreshTokenHash()` executes `SELECT ... FOR UPDATE` (`LockModeType.PESSIMISTIC_WRITE`). This prevents concurrent replay attacks or race conditions where the same token is submitted simultaneously.
4. **Validation:** Checks if session is absent, already revoked (`revokedAt != null`), or expired (`expiresAt <= now`). If any condition fails, throws `InvalidRefreshTokenException` (HTTP 401).
5. **Token Rotation:** The current session is immediately revoked: `oldSession.setRevokedAt(OffsetDateTime.now(UTC))`. A brand new refresh token and `UserSession` are created and linked to the same user and device.
6. **Token Minting & Response:** A fresh JWT access token and new refresh token pair are returned in `AuthResponse`.

---

## 1.4 Endpoint: User Logout

* **HTTP Method & Route:** `POST /api/v1/auth/logout`
* **Content-Type:** `application/json`
* **Security:** Public (Authenticated via refresh token body)

### Pipeline Flowchart
```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Controller as AuthController
    participant Service as AuthServiceImpl
    participant SessionRepo as UserSessionRepository
    participant DB as PostgreSQL (user_sessions)

    Client->>Controller: POST /api/v1/auth/logout { "refreshToken": "..." }
    Controller->>Service: logout(request)
    Service->>Service: Hash refreshToken with SHA-256
    Service->>SessionRepo: findByRefreshTokenHash(hash)
    SessionRepo->>DB: SELECT * FROM user_sessions WHERE refresh_token_hash = ? FOR UPDATE
    DB-->>SessionRepo: UserSession (if exists)
    opt Session Exists & revoked_at is NULL
        Service->>SessionRepo: session.setRevokedAt(NOW)
        SessionRepo->>DB: UPDATE user_sessions SET revoked_at = NOW WHERE id = ?
    end
    Service-->>Controller: void
    Controller-->>Client: 204 No Content
```

### Detailed Pipeline Stages
1. **Input:** `LogoutRequest(refreshToken)` validated for `@NotBlank`.
2. **Hash & Lookup:** Hashes the token with SHA-256 and retrieves the session with pessimistic write lock.
3. **Revocation:** If present and not yet revoked, marks `revokedAt = OffsetDateTime.now(ZoneOffset.UTC)`.
4. **Persistence:** Hibernate triggers `UPDATE user_sessions SET revoked_at = NOW() WHERE id = ?`.
5. **Response:** Controller returns `ResponseEntity.noContent().build()` (HTTP 204 No Content with empty body).

---

# 2. ContactController (`/api/v1/contacts`)

The `ContactController` manages contact discovery, contact creation, address book listing, and contact deletion. All endpoints require a valid JWT `Authorization: Bearer <token>` header.

---

## 2.1 Endpoint: Search User by Identifier

* **HTTP Method & Route:** `GET /api/v1/contacts/search?identifier={emailOrPhone}`
* **Security:** Requires Authentication (`CurrentUserService.getCurrentUser()`)

### Pipeline Flowchart
```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Security as JwtAuthenticationFilter
    participant Controller as ContactController
    participant Service as ContactServiceImpl
    participant Current as CurrentUserServiceImpl
    participant UserRepo as UserRepository
    participant ContactRepo as ContactRepository
    participant DB as PostgreSQL

    Client->>Security: GET /api/v1/contacts/search?identifier=... (Bearer JWT)
    Security->>Security: Verify JWT -> Populate SecurityContextHolder
    Security->>Controller: Delegate to ContactController.search(identifier)
    Controller->>Service: search(identifier)
    Service->>Current: getCurrentUser()
    Current->>UserRepo: findByEmail(auth.getName())
    UserRepo->>DB: SELECT * FROM users WHERE email = ?
    DB-->>Current: Current User entity (owner)
    Service->>UserRepo: findByEmail(identifier) OR findByPhone(identifier)
    UserRepo->>DB: SELECT * FROM users WHERE email = ? (or phone = ?)
    DB-->>Service: Target User entity (found)
    Service->>Service: Validate owner.getId() != found.getId()
    Service->>ContactRepo: existsByOwnerIdAndContactUserId(owner.id, found.id)
    ContactRepo->>DB: SELECT count(*) > 0 FROM contacts WHERE owner_id = ? AND contact_user_id = ?
    DB-->>Service: boolean isContact
    Service->>Service: ContactMapper.toUserSummary(found, isContact)
    Service-->>Controller: UserSummaryResponse DTO
    Controller-->>Client: 200 OK + UserSummaryResponse JSON
```

### Detailed Pipeline Stages
1. **Authentication:** `JwtAuthenticationFilter` validates the JWT token.
2. **Current User Resolution:** `CurrentUserServiceImpl.getCurrentUser()` reads the authenticated email from `SecurityContextHolder.getContext().getAuthentication().getName()` and fetches the `User` from `UserRepository`.
3. **Target User Lookup:** Checks `IdentifierNormalizer.isEmail(identifier)`:
   * If email: queries `UserRepository.findByEmail(IdentifierNormalizer.email(identifier))`.
   * If phone: queries `UserRepository.findByPhone(IdentifierNormalizer.phone(identifier))`.
   * If not found: throws `ResourceNotFoundException("No user found with this email or phone")` (HTTP 404).
4. **Self-check:** If `owner.getId().equals(found.getId())`, throws `BadRequestException("You cannot add yourself")` (HTTP 400).
5. **Relationship Check:** Queries `ContactRepository.existsByOwnerIdAndContactUserId(owner.getId(), found.getId())`.
6. **Data Mapping:** Returns `UserSummaryResponse`:
   ```json
   {
     "id": "e229a43a-79bb-49e3-85f0-6a75a74e9b99",
     "name": "Jane Smith",
     "phone": "+1987654321",
     "email": "jane@example.com",
     "profilePhoto": "avatar2.png",
     "statusText": "Available",
     "isContact": false
   }
   ```

---

## 2.2 Endpoint: Add Contact

* **HTTP Method & Route:** `POST /api/v1/contacts`
* **Content-Type:** `application/json`
* **Security:** Requires Authentication

### Pipeline Flowchart
```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Controller as ContactController
    participant Service as ContactServiceImpl
    participant UserRepo as UserRepository
    participant ContactRepo as ContactRepository
    participant DB as PostgreSQL (contacts)

    Client->>Controller: POST /api/v1/contacts { "identifier": "...", "nickname": "..." }
    Controller->>Service: add(request)
    Service->>Service: getCurrentUser() -> owner
    Service->>UserRepo: find by identifier -> target user
    Service->>Service: Check owner.id != target.id
    Service->>ContactRepo: existsByOwnerIdAndContactUserId(owner.id, target.id)
    alt Already a contact
        Service-->>Controller: throw DuplicateResourceException
        Controller-->>Client: 409 Conflict
    end
    Service->>ContactRepo: saveAndFlush(Contact entity)
    ContactRepo->>DB: INSERT INTO contacts (id, owner_id, contact_user_id, nickname, created_at) VALUES (...)
    DB-->>ContactRepo: Saved Contact
    Service->>Service: ContactMapper.toResponse(contact)
    Service-->>Controller: ContactResponse DTO
    Controller-->>Client: 201 Created + ContactResponse JSON
```

### Detailed Pipeline Stages
1. **Validation:** `AddContactRequest`:
   * `identifier`: string (`@NotBlank`)
   * `nickname`: string (max 50 chars, optional)
2. **Self-Addition & Pre-existence Checks:**
   * Prevents adding oneself (`BadRequestException`).
   * Calls `ContactRepository.existsByOwnerIdAndContactUserId()`. If `true`, throws `DuplicateResourceException("User is already in your contacts")`.
3. **Contact Creation & Persistence:**
   * Instantiates `Contact`, setting `owner`, `contactUser`, and trimmed `nickname`.
   * Saves via `ContactRepository.saveAndFlush(c)`.
   * Catches any `DataIntegrityViolationException` from the PostgreSQL unique constraint `uk_contacts_owner_contact_user (owner_id, contact_user_id)` and translates it to `DuplicateResourceException`.
4. **Database Execution:**
   ```sql
   INSERT INTO contacts (id, owner_id, contact_user_id, nickname, created_at)
   VALUES (gen_random_uuid(), 'owner-uuid', 'contact-uuid', 'Best Friend', NOW());
   ```
5. **Response:** Status `201 Created`, returning `ContactResponse`:
   ```json
   {
     "id": "c86e0821-6d7c-48be-9b34-8c8bc9447472",
     "contactUser": {
       "id": "e229a43a-79bb-49e3-85f0-6a75a74e9b99",
       "name": "Jane Smith",
       "phone": "+1987654321",
       "email": "jane@example.com",
       "profilePhoto": "avatar2.png",
       "statusText": "Available",
       "isContact": true
     },
     "nickname": "Best Friend",
     "createdAt": "2026-10-31T15:10:00Z"
   }
   ```

---

## 2.3 Endpoint: List Contacts

* **HTTP Method & Route:** `GET /api/v1/contacts?q={query}&page=0&size=20&sort=contactUser.name,asc`
* **Security:** Requires Authentication

### Pipeline Flowchart
```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Controller as ContactController
    participant Service as ContactServiceImpl
    participant ContactRepo as ContactRepository
    participant DB as PostgreSQL (contacts JOIN users)

    Client->>Controller: GET /api/v1/contacts?q=jane&page=0&size=20
    Controller->>Service: list(q, pageable)
    Service->>Service: getCurrentUser() -> ownerId
    alt Query 'q' is present
        Service->>ContactRepo: findByOwnerIdAndContactUserNameContainingIgnoreCaseOrOwnerIdAndNicknameContainingIgnoreCase(...)
    else Query 'q' is absent
        Service->>ContactRepo: findByOwnerId(ownerId, pageable)
    end
    Note over ContactRepo,DB: @EntityGraph(attributePaths = "contactUser") prevents N+1 queries
    ContactRepo->>DB: SELECT c.*, u.* FROM contacts c LEFT JOIN users u ON c.contact_user_id = u.id WHERE c.owner_id = ? ... ORDER BY ... LIMIT 20 OFFSET 0
    DB-->>ContactRepo: Page<Contact>
    Service->>Service: Map to Page<ContactResponse>
    Service-->>Controller: Page<ContactResponse>
    Controller-->>Client: 200 OK + Paginated JSON
```

### Detailed Pipeline Stages
1. **Query Parameters:**
   * `q`: optional search filter.
   * `pageable`: page index (default 0), page size (default 20), sort (default `contactUser.name` ascending).
2. **Optimized Repository Query:**
   * Both repository queries use `@EntityGraph(attributePaths = "contactUser")`, ensuring that the linked `User` entity is fetched in the single join query rather than causing lazy N+1 select queries.
   * If `q` is null/blank:
     ```sql
     SELECT c.*, u.* FROM contacts c
     LEFT JOIN users u ON c.contact_user_id = u.id
     WHERE c.owner_id = ?
     ORDER BY u.name ASC LIMIT 20 OFFSET 0;
     ```
   * If `q` is provided:
     ```sql
     SELECT c.*, u.* FROM contacts c
     LEFT JOIN users u ON c.contact_user_id = u.id
     WHERE (c.owner_id = ? AND LOWER(u.name) LIKE LOWER('%jane%'))
        OR (c.owner_id = ? AND LOWER(c.nickname) LIKE LOWER('%jane%'))
     ORDER BY u.name ASC LIMIT 20 OFFSET 0;
     ```
3. **Response:** Spring Data `Page<ContactResponse>` containing `content`, `pageable`, `totalElements`, `totalPages`, `last`, and `first`.

---

## 2.4 Endpoint: Delete Contact

* **HTTP Method & Route:** `DELETE /api/v1/contacts/{contactId}`
* **Security:** Requires Authentication

### Pipeline Flowchart
```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Controller as ContactController
    participant Service as ContactServiceImpl
    participant ContactRepo as ContactRepository
    participant DB as PostgreSQL (contacts)

    Client->>Controller: DELETE /api/v1/contacts/{contactId}
    Controller->>Service: delete(contactId)
    Service->>Service: getCurrentUser() -> ownerId
    Service->>ContactRepo: findByIdAndOwnerId(contactId, ownerId)
    ContactRepo->>DB: SELECT * FROM contacts WHERE id = ? AND owner_id = ?
    DB-->>ContactRepo: Contact entity (or empty)
    alt Contact Not Found
        Service-->>Controller: throw ResourceNotFoundException
        Controller-->>Client: 404 Not Found
    end
    Service->>ContactRepo: delete(contact)
    ContactRepo->>DB: DELETE FROM contacts WHERE id = ?
    Service-->>Controller: void
    Controller-->>Client: 204 No Content
```

### Detailed Pipeline Stages
1. **Security Isolation:** Searches specifically by both contact UUID and authenticated `ownerId` via `ContactRepository.findByIdAndOwnerId(id, ownerId)`. This prevents users from deleting contacts belonging to other users.
2. **Missing Entity Handling:** If no record matches, throws `ResourceNotFoundException("Contact not found")` (HTTP 404).
3. **Database Deletion:** Executes SQL `DELETE FROM contacts WHERE id = ?`.
4. **Response:** Controller annotated with `@ResponseStatus(HttpStatus.NO_CONTENT)` outputs HTTP 204.

---

# 3. ChatController (`/api/v1/chats`)

The `ChatController` handles listing user chats with preview metadata, creating direct chats between contacts, and reading message history with participant authorization checks.

---

## 3.1 Endpoint: List Chats / Conversations

* **HTTP Method & Route:** `GET /api/v1/chats?page=0&size=20`
* **Security:** Requires Authentication

### Pipeline Flowchart
```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Controller as ChatController
    participant Service as ChatServiceImpl
    participant MemberRepo as ConversationMemberRepository
    participant ContactRepo as ContactRepository
    participant MsgRepo as MessageRepository
    participant DB as PostgreSQL

    Client->>Controller: GET /api/v1/chats?page=0&size=20
    Controller->>Service: list(pageable)
    Service->>Service: getCurrentUser() -> me
    Service->>MemberRepo: findByUserId(me.id)
    MemberRepo->>DB: SELECT cm.*, c.* FROM conversation_members cm JOIN conversations c ON cm.conversation_id = c.id WHERE cm.user_id = ?
    DB-->>MemberRepo: List<ConversationMember>
    opt No chats
        Service-->>Controller: Page.empty(pageable)
    end
    Service->>MemberRepo: findByConversationIdIn(chatIds)
    MemberRepo->>DB: SELECT cm.*, u.*, c.* FROM conversation_members cm JOIN users u ... WHERE conversation_id IN (...)
    DB-->>MemberRepo: Group members by conversationId
    Service->>ContactRepo: findByOwnerIdAndContactUserIdIn(me.id, peerUserIds)
    ContactRepo->>DB: SELECT * FROM contacts WHERE owner_id = ? AND contact_user_id IN (...)
    DB-->>ContactRepo: User's saved contacts map
    Service->>MsgRepo: findLatestForConversations(chatIds)
    MsgRepo->>DB: JPQL subquery: latest message per conversation
    DB-->>MsgRepo: Map<chatId, latestMessage>
    Service->>Service: Aggregate summaries, resolve nicknames, sort by lastMessageAt DESC
    Service->>Service: Manual sublist pagination
    Service-->>Controller: Page<ChatSummaryResponse>
    Controller-->>Client: 200 OK + Paginated ChatSummaryResponse JSON
```

### Detailed Pipeline Stages

#### Stage 1: Chat Membership Discovery
* **Execution:** Retrieves all conversations the user is a member of:
  ```sql
  SELECT cm.*, c.* FROM conversation_members cm
  JOIN conversations c ON cm.conversation_id = c.id
  WHERE cm.user_id = ?;
  ```
* If empty, immediately returns `Page.empty(pageable)`.

#### Stage 2: Batch Hydration (Eliminating N+1 Queries)
* **Execution:**
  1. Gathers all conversation UUIDs: `List<UUID> ids`.
  2. Batch-fetches all members across all conversations:
     ```sql
     SELECT cm.*, u.*, c.* FROM conversation_members cm
     JOIN users u ON cm.user_id = u.id
     JOIN conversations c ON cm.conversation_id = c.id
     WHERE cm.conversation_id IN (?, ?, ...);
     ```
     Grouped in memory by `conversationId`.
  3. Gathers distinct peer user IDs and queries `ContactRepository.findByOwnerIdAndContactUserIdIn(me.getId(), peerIds)` to resolve any personal nicknames assigned to contacts.
  4. Batch-fetches the latest message for each conversation in a single query via `MessageRepository.findLatestForConversations()`:
     ```sql
     SELECT m.*, s.* FROM messages m
     JOIN users s ON m.sender_id = s.id
     WHERE m.conversation_id IN (:ids)
       AND m.sent_at = (
           SELECT MAX(m2.sent_at) FROM messages m2 WHERE m2.conversation_id = m.conversation_id
       );
     ```

#### Stage 3: Summary Computation & Nickname Resolution
* For each conversation:
  * For `direct` chats: Identifies the other participant. Resolves conversation title dynamically:
    1. Check if the other user exists in `contactsByUser` and has a `nickname`. If so, use nickname.
    2. Else, use the other user's real `name`.
    3. Profile photo URL resolved to `/uploads/{profilePhoto}`.
  * For group chats: Uses `c.getTitle()`.
  * Builds `MessagePreviewResponse(body, sentAt, senderId)` from the latest message.
  * Sets `lastMessageAt`: defaults to last message timestamp, or falls back to `conversation.getUpdatedAt()`.

#### Stage 4: Sorting & In-Memory Pagination
* Sorts entire list using `Comparator.comparing(ChatSummaryResponse::lastMessageAt, Comparator.nullsLast(Comparator.reverseOrder()))`.
* Slices by `pageable.getOffset()` and `pageable.getPageSize()`, wrapped in `PageImpl`.

#### Stage 5: Response Payload
```json
{
  "content": [
    {
      "id": "78a87b8b-d7b1-4c74-90aa-9a707fb7b420",
      "type": "direct",
      "title": "Jane Best Friend",
      "image": "/uploads/jane-profile.jpg",
      "lastMessage": {
        "body": "Hey! Are you free today?",
        "sentAt": "2026-10-31T15:20:00Z",
        "senderId": "e229a43a-79bb-49e3-85f0-6a75a74e9b99"
      },
      "unreadCount": 0,
      "lastMessageAt": "2026-10-31T15:20:00Z"
    }
  ],
  "totalElements": 1,
  "totalPages": 1
}
```

---

## 3.2 Endpoint: Create or Get Direct Chat

* **HTTP Method & Route:** `POST /api/v1/chats/direct`
* **Content-Type:** `application/json`
* **Security:** Requires Authentication

### Pipeline Flowchart
```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Controller as ChatController
    participant Service as ChatServiceImpl
    participant ContactRepo as ContactRepository
    participant ChatRepo as ConversationRepository
    participant MemberRepo as ConversationMemberRepository
    participant UserRepo as UserRepository
    participant DB as PostgreSQL

    Client->>Controller: POST /api/v1/chats/direct { "contactUserId": "..." }
    Controller->>Service: direct(request)
    Service->>Service: getCurrentUser() -> me
    Service->>ContactRepo: existsByOwnerIdAndContactUserId(me.id, contactUserId)
    alt Not in contacts
        Service-->>Controller: throw AccessDeniedException
        Controller-->>Client: 403 Forbidden
    end
    Service->>Service: Compute directKey = min(me.id, contactUserId) + ":" + max(...)
    Service->>ChatRepo: findByDirectKey(directKey)
    ChatRepo->>DB: SELECT * FROM conversations WHERE direct_key = ?
    DB-->>ChatRepo: Conversation (if already exists)
    alt Conversation exists
        Service-->>Controller: Return existing chat summary
    else Conversation does not exist
        Service->>UserRepo: findById(contactUserId)
        Service->>ChatRepo: saveAndFlush(new Conversation(type="direct", directKey=key))
        ChatRepo->>DB: INSERT INTO conversations (...)
        Service->>MemberRepo: save(ConversationMember for me)
        Service->>MemberRepo: save(ConversationMember for contactUser)
        MemberRepo->>DB: INSERT INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (...) [2 rows]
        Service-->>Controller: Return newly created chat summary
    end
    Controller-->>Client: 200 OK + ChatSummaryResponse JSON
```

### Detailed Pipeline Stages

#### Stage 1: Validation & Contact Relationship Requirement
* **Input:** `DirectChatRequest(contactUserId)` with `@NotNull`.
* **Business Rule:** Direct conversations can only be started with existing contacts.
  ```java
  if (!contacts.existsByOwnerIdAndContactUserId(me.getId(), req.contactUserId()))
      throw new AccessDeniedException("You can start a direct chat only with one of your contacts");
  ```
  Returns HTTP 403 Forbidden if not in contacts.

#### Stage 2: Deterministic Bidirectional Direct Key
* Rather than storing separate conversations or having ordering ambiguity, a deterministic key is calculated:
  ```java
  private String key(UUID a, UUID b) {
      return a.compareTo(b) < 0 ? a + ":" + b : b + ":" + a;
  }
  ```
* This guarantees that whether User A initiates with User B, or User B initiates with User A, the exact same key is queried.

#### Stage 3: Lookup or Concurrent Creation
1. Queries `ConversationRepository.findByDirectKey(key)`.
2. **If found:** Returns summary of existing conversation.
3. **If absent:**
   * Finds target user via `UserRepository.findById(contactUserId)`.
   * Creates `Conversation(type = "direct", createdBy = me, directKey = key)`.
   * Saves via `chats.saveAndFlush(c)`.
   * **Concurrency Handling:** If two users initiate a chat with each other simultaneously, database unique constraint on `direct_key` triggers `DataIntegrityViolationException`. The catch block gracefully recovers by re-querying `chats.findByDirectKey(key)`.
   * Adds both users as `ConversationMember` with role `member` and `joinedAt = now(UTC)`.
* **Database Queries:**
  ```sql
  SELECT * FROM conversations WHERE direct_key = '01f3...:e229...';
  -- If not exists:
  INSERT INTO conversations (id, type, direct_key, created_by, created_at, updated_at)
  VALUES ('c-uuid', 'direct', '01f3...:e229...', 'me-uuid', NOW(), NOW());
  INSERT INTO conversation_members (conversation_id, user_id, role, joined_at)
  VALUES ('c-uuid', 'me-uuid', 'member', NOW()),
         ('c-uuid', 'target-uuid', 'member', NOW());
  ```

#### Stage 4: Response
* Builds and returns `ChatSummaryResponse` for the direct conversation.

---

## 3.3 Endpoint: Get Chat Messages

* **HTTP Method & Route:** `GET /api/v1/chats/{chatId}/messages?page=0&size=30&sort=sentAt,desc`
* **Security:** Requires Authentication + Participant Membership Validation

### Pipeline Flowchart
```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Controller as ChatController
    participant Service as ChatServiceImpl
    participant Access as ChatAccessValidatorImpl
    participant MemberRepo as ConversationMemberRepository
    participant MsgRepo as MessageRepository
    participant DB as PostgreSQL

    Client->>Controller: GET /api/v1/chats/{chatId}/messages?page=0&size=30
    Controller->>Service: messages(chatId, pageable)
    Service->>Service: getCurrentUser() -> me
    Service->>Access: assertParticipant(chatId, me.id)
    Access->>MemberRepo: existsByConversationIdAndUserId(chatId, me.id)
    MemberRepo->>DB: SELECT count(*) > 0 FROM conversation_members WHERE conversation_id = ? AND user_id = ?
    DB-->>Access: boolean
    alt Not a participant
        Access-->>Controller: throw ResourceNotFoundException("Chat not found")
        Controller-->>Client: 404 Not Found (Information hiding prevents leaking chat existence)
    end
    Service->>MsgRepo: findByConversationIdOrderBySentAtDesc(chatId, pageable)
    MsgRepo->>DB: SELECT * FROM messages WHERE conversation_id = ? ORDER BY sent_at DESC LIMIT 30 OFFSET 0
    DB-->>MsgRepo: Page<Message>
    Service->>Service: Map to Page<MessageResponse>
    Service-->>Controller: Page<MessageResponse>
    Controller-->>Client: 200 OK + Paginated MessageResponse JSON
```

### Detailed Pipeline Stages

#### Stage 1: Route Binding & Default Pagination
* `chatId`: extracted from `@PathVariable UUID chatId`.
* `pageable`: `@PageableDefault(size = 30, sort = "sentAt", direction = Sort.Direction.DESC)`.

#### Stage 2: Security & Authorization Check (`ChatAccessValidator`)
* **Security Principle:** The system enforces strict isolation between conversations.
* Calls `ChatAccessValidator.assertParticipant(chatId, me.getId())`.
* Checks `ConversationMemberRepository.existsByConversationIdAndUserId(chatId, userId)`.
* **Important Security Detail:** If the user is not a participant, it throws `ResourceNotFoundException("Chat not found")` rather than `AccessDeniedException`. This hides the existence of private chats from unauthorized users, preventing user enumeration or chat sniffing.

#### Stage 3: Message History Query
* Executes `MessageRepository.findByConversationIdOrderBySentAtDesc(chatId, pageable)`:
  ```sql
  SELECT m.id, m.sender_id, m.content_type, m.body, m.sent_at
  FROM messages m
  WHERE m.conversation_id = ?
  ORDER BY m.sent_at DESC
  LIMIT 30 OFFSET 0;
  ```

#### Stage 4: DTO Transformation & Response
* Each `Message` entity maps to `MessageResponse`:
  ```json
  {
    "content": [
      {
        "id": "184ce961-0d3a-449e-b9b0-9db6e5114be0",
        "senderId": "e229a43a-79bb-49e3-85f0-6a75a74e9b99",
        "contentType": "text",
        "body": "See you soon!",
        "sentAt": "2026-10-31T15:25:00Z"
      }
    ],
    "pageable": {
      "pageNumber": 0,
      "pageSize": 30
    },
    "totalElements": 1,
    "totalPages": 1
  }
  ```

---

# 4. Database Schema & Data Dictionary

| Table Name | Primary Key | Foreign Keys | Key Constraints & Indexes | Description |
| :--- | :--- | :--- | :--- | :--- |
| **`users`** | `id` (UUID) | None | `UNIQUE(email)`, `UNIQUE(phone)` | User account profile, credentials (BCrypt), avatar path, last activity timestamp. |
| **`devices`** | `id` (UUID) | `user_id` -> `users(id)` | Foreign Key `user_id` | Registered client hardware devices, push notification tokens, and platforms. |
| **`user_sessions`** | `id` (UUID) | `user_id` -> `users(id)`, `device_id` -> `devices(id)` | `UNIQUE(refresh_token_hash)` | Active authentication sessions, token expiry, and revocation tracking. |
| **`contacts`** | `id` (UUID) | `owner_id` -> `users(id)`, `contact_user_id` -> `users(id)` | `UNIQUE(owner_id, contact_user_id)`, `INDEX(owner_id)` | User contact relationships with custom nicknames. |
| **`conversations`** | `id` (UUID) | `created_by` -> `users(id)` | `UNIQUE(direct_key)` | Direct and group conversations. `direct_key` ensures single 1-on-1 chats. |
| **`conversation_members`** | `(conversation_id, user_id)` (Composite) | `conversation_id` -> `conversations(id)`, `user_id` -> `users(id)` | Primary Key `(conversation_id, user_id)` | Membership join table, participation roles, muted and archived statuses. |
| **`messages`** | `id` (UUID) | `conversation_id` -> `conversations(id)`, `sender_id` -> `users(id)` | Index on `(conversation_id, sent_at DESC)` | Conversation messages, content type (text/media), deletion/edit timestamps. |
| **`attachments`** | `id` (UUID) | `message_id` -> `messages(id)` | Foreign Key `message_id` | Media attachments metadata (files, images, audio, video). |

---

# 5. Error Handling & HTTP Status Matrix

| Exception Class | Trigger Condition | HTTP Status | Response Payload |
| :--- | :--- | :--- | :--- |
| **`BindException` / `MethodArgumentNotValidException`** | Validation annotation failure on request parameters or body (`@NotBlank`, `@Size`, `@Pattern`, `@Email`) | `400 Bad Request` | `{"timestamp": "...", "status": 400, "error": {"field": "message"}, "path": "..."}` |
| **`BadRequestException` / `IllegalArgumentException`** | Adding self as contact, invalid arguments | `400 Bad Request` | `{"timestamp": "...", "status": 400, "error": "You cannot add yourself", "path": "..."}` |
| **`InvalidFileException` / `MaxUploadSizeExceededException`** | Uploaded avatar is not an allowed image format or exceeds 2MB size limit | `400 Bad Request` | `{"timestamp": "...", "status": 400, "error": "File is too large", "path": "..."}` |
| **`InvalidCredentialsException`** | Bad email, phone number, or invalid password during login | `401 Unauthorized` | `{"timestamp": "...", "status": 401, "error": "Invalid credentials", "path": "..."}` |
| **`InvalidRefreshTokenException`** | Refresh token not found in database, expired, or previously revoked | `401 Unauthorized` | `{"timestamp": "...", "status": 401, "error": "Invalid refresh token", "path": "..."}` |
| **`AccessDeniedException`** | Attempting direct chat with non-contact, unauthenticated requests | `403 Forbidden` | `{"timestamp": "...", "status": 403, "error": "Forbidden", "path": "..."}` |
| **`ResourceNotFoundException`** | User not found, contact not found, or chat not found / unauthorized | `404 Not Found` | `{"timestamp": "...", "status": 404, "error": "Chat not found", "path": "..."}` |
| **`DuplicateResourceException` / `DataIntegrityViolationException`** | Email or phone already in use during registration; contact already added | `409 Conflict` | `{"timestamp": "...", "status": 409, "error": "Email is already in use", "path": "..."}` |
| **`Exception`** | Unhandled internal runtime exception | `500 Internal Server Error` | `{"timestamp": "...", "status": 500, "error": "An unexpected error occurred", "path": "..."}` |

---

# 6. Real-Time Delivery Setup and Client Contract

Messages and receipts live in PostgreSQL. RabbitMQ and Redis are coordination and delivery accelerators; neither stores message content. RabbitMQ message bodies contain identifiers only. The WebSocket push payload is loaded from PostgreSQL immediately before it is sent to the recipient.

## Local services on Windows

### PostgreSQL

Run PostgreSQL on `localhost:5432` and create the database configured by `spring.datasource.url` (`Communication` by default). Set `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD` for a local or hosted database. Hibernate `ddl-auto=update` creates the added message, receipt, and outbox columns and tables.

### RabbitMQ

1. Install a current Erlang/OTP build supported by RabbitMQ, then install RabbitMQ Server using the official Windows installer.
2. Enable the management plugin from an elevated command prompt in RabbitMQ's `sbin` directory: `rabbitmq-plugins.bat enable rabbitmq_management`.
3. Start the RabbitMQ service and open [http://localhost:15672](http://localhost:15672). The default local account is `guest` / `guest`; guest access is restricted to localhost.
4. For a shared or production broker, create a dedicated `chat` virtual host, a non-guest user, and grant that user permissions on the vhost. Configure `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD`, and `RABBITMQ_VIRTUAL_HOST`.

The application declares `chat.events`, `chat.retry`, `chat.dlx`, `chat.push`, and `chat.push.fanout`, the delivery/retry/DLQ queues, and one short-lived push queue per running instance. The management UI's **Queues and Streams** page shows queue depth, consumers, and DLQ messages.

### Redis

Choose one local option:

- **WSL:** install Redis in a supported Linux distribution, start `redis-server`, and expose it on `localhost:6379`.
- **Memurai:** install the Windows compatible Redis server and leave it listening on `localhost:6379`.

Set `REDIS_HOST`, `REDIS_PORT`, `REDIS_USERNAME`, and `REDIS_PASSWORD` as needed. To run without Redis, set `REDIS_ENABLED=false`; this uses in-memory rate limits, locks, typing, unread counts, and local presence with RabbitMQ fanout for push routing. PostgreSQL remains authoritative.

Redis inspection examples (run from WSL or a Redis CLI):

```text
redis-cli HGETALL chat:presence:<user-uuid>
redis-cli TTL chat:presence:<user-uuid>
redis-cli HGETALL chat:unread:<user-uuid>
redis-cli GET chat:typing:<chat-uuid>:<user-uuid>
redis-cli TTL chat:typing:<chat-uuid>:<user-uuid>
redis-cli GET chat:rl:send:<user-uuid>
redis-cli GET chat:lock:retry-scheduler
```

To inspect currently tracked online users without blocking Redis, scan the presence keys and check each hash:

```text
redis-cli --scan --pattern 'chat:presence:*'
redis-cli HLEN chat:presence:<user-uuid>
```

Presence hash values include instance ID, connection time, and last heartbeat. Presence keys expire after 60 seconds and heartbeat every 20 seconds. Unread and rate-limit keys also expire; typing keys expire after 5 seconds. Do not put message bodies, JWTs, or passwords in Redis.

## WebSocket client contract

Connect to `/ws` and send the JWT on the STOMP `CONNECT` frame as `Authorization: Bearer <access-token>`. The server sets the STOMP principal from the token subject's user record; the client never supplies a sender ID. Subscribe to:

- `/user/queue/messages` for pushed or replayed messages.
- `/user/queue/acks` for server, delivered, and read acknowledgements.
- `/user/queue/errors` for structured request errors, including `RATE_LIMITED`.
- `/user/queue/typing` for ephemeral typing indicators.

Send application frames to these destinations:

| Destination | Example JSON |
| --- | --- |
| `/app/chat.send` | `{"clientMessageId":"<new-uuid>","chatId":"<chat-uuid>","type":"TEXT","content":"hello"}` |
| `/app/chat.ack.delivered` | `{"messageIds":["<message-uuid>"]}` |
| `/app/chat.ack.read` | `{"chatId":"<chat-uuid>","upToMessageId":"<message-uuid>"}` |
| `/app/chat.typing` | `{"chatId":"<chat-uuid>","typing":true}` |

Generate a fresh `clientMessageId` UUID before the first send and reuse it for every retry of that same logical send. The server replies with `SERVER_ACK` after PostgreSQL commits. The client should deduplicate incoming messages by `messageId`, then send `DELIVERED_ACK` only after its device receives the message and `READ_ACK` after the user reads through the selected message. Online presence alone never marks a receipt delivered.

On reconnect, subscribe to `/user/queue/messages` to start server-side pending delivery. The client can also resync through `GET /api/v1/messages/pending?afterId=<message-uuid>&limit=100`. For history, request `GET /api/v1/chats/{chatId}/messages?limit=30`, then pass the oldest returned `messageId` as `beforeId` for the next page. Legacy page/size pagination remains available when cursor parameters are omitted. All message-history and pending endpoints check membership and exclude expired messages.

## Delivery sequences

1. **Online:** the send transaction writes the message, PENDING receipts, and an IDs-only outbox event. The relay publishes after commit and confirms RabbitMQ acceptance. The delivery consumer checks presence, routes a push event to each owning instance, and that instance loads the content from PostgreSQL and pushes it over STOMP. Only the client DELIVERED acknowledgement changes receipt state.
2. **Offline then reconnect:** no Redis owner means the delivery consumer acknowledges the RabbitMQ event while receipts remain PENDING in PostgreSQL. On `/user/queue/messages` subscription, the asynchronous dispatcher replays unexpired pending messages in batches and rebuilds unread counters.
3. **Retry and DLQ:** delivery failures are sent through the 5-second, 30-second, and 5-minute retry queues. After the configured retry count, the event is copied to `chat.delivery.dlq`. Push events are intentionally ephemeral; PENDING PostgreSQL receipts and reconnect delivery remain the recovery path.
4. **Crash after commit before publish:** the message and outbox event commit together. If the process dies before publishing, another relay instance claims the NEW outbox row with `FOR UPDATE SKIP LOCKED` and publishes it later.
5. **Instance crash with stale presence:** per-session heartbeats refresh the presence hash and its TTL. A crashed instance stops refreshing it; stale sessions expire within the TTL or are pruned during presence reads.
6. **Redis outage:** operations use the in-memory fallback and log a Redis fallback warning. Delivery routing uses the fanout exchange so any instance with a local socket can push. If a push is lost, the PostgreSQL receipt remains PENDING and reconnect replay can deliver it.
7. **Expiration:** expiration batches change PENDING receipts to EXPIRED and apply `NULLIFY` (default) or `DELETE` to expired message content. Queries and consumers filter by `expires_at`, so an overdue message is not delivered while the scheduler is waiting.
8. **Two instances:** Redis presence records the instance IDs that own each recipient's sessions. The delivery consumer routes to `chat.push` using those IDs; only the instance whose `SimpUserRegistry` has the local session sends the STOMP frame. With Redis disabled, each instance uses an exclusive fanout queue and checks its own local registry.

## Operations

- **RabbitMQ management:** inspect `chat.delivery.q`, each retry queue, `chat.delivery.dlq`, ready/unacknowledged counts, consumer counts, and publisher/consumer rates. To replay a DLQ item, inspect the IDs-only JSON body and republish it from the management UI to `chat.events` with routing key `message.created`. The consumer reloads PostgreSQL state and safely ignores non-PENDING/expired receipts.
- **PostgreSQL:** monitor NEW/FAILED outbox rows and PENDING receipts. Outbox rows with `FAILED` status need operator review; published rows older than `app.outbox.cleanup-days` are removed in batches.
- **Redis:** use the examples above to inspect presence, unread, typing, rate-limit, and lock keys. Every key is under the `chat:` namespace and has a TTL.
- **Metrics:** `/actuator/metrics` exposes `chat.outbox.new`, `chat.outbox.failed`, `chat.receipts.pending`, and `chat.redis.fallbacks`. Also watch RabbitMQ queue depth/DLQ size, active consumers, outbox backlog, pending receipt count, and Redis fallback warning volume.

There is no Docker requirement. A local `docker-compose.yml` can be added as an optional development convenience, but the configuration assumes services on localhost by default.

