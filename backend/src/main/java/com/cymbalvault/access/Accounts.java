package com.cymbalvault.access;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** The tables of the accounts, of admin rights waiting for an account and of their history. */
@Repository
class Accounts {

  private static final String COLUMNS =
      "id, email, email_verified, display_name, password_hash, google_subject, role, owner,"
          + " language, session_version, created_at, last_sign_in_at, disabled";

  private static final RowMapper<Account> ACCOUNT = Accounts::account;

  record Grant(String email, String grantedBy, Instant grantedAt) {}

  private final JdbcTemplate jdbc;

  Accounts(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  Optional<Account> byId(UUID id) {
    return one("where id = ?", id);
  }

  Optional<Account> byEmail(String email) {
    return one("where email = ?", email);
  }

  Optional<Account> byGoogleSubject(String subject) {
    return one("where google_subject = ?", subject);
  }

  Optional<Account> owner() {
    return one("where owner", new Object[0]);
  }

  /** Admins first by the owner, then by email. */
  List<Account> admins() {
    return jdbc.query(
        "select "
            + COLUMNS
            + " from access.account where role = 'ADMIN' order by owner desc, email",
        ACCOUNT);
  }

  void insert(Account account) {
    jdbc.update(
        "insert into access.account ("
            + COLUMNS
            + ") values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        account.id(),
        account.email(),
        account.emailVerified(),
        account.displayName(),
        account.passwordHash(),
        account.googleSubject(),
        account.role().name(),
        account.owner(),
        account.language(),
        account.sessionVersion(),
        Timestamp.from(account.createdAt()),
        account.lastSignInAt() == null ? null : Timestamp.from(account.lastSignInAt()),
        account.disabled());
  }

  /** The owner's row follows the settings. */
  void updateOwner(UUID id, String email, String name, String googleSubject) {
    jdbc.update(
        """
        update access.account
           set email = ?, email_verified = true, display_name = ?, google_subject = ?,
               role = 'ADMIN', disabled = false
         where id = ?\
        """,
        email,
        name,
        googleSubject,
        id);
  }

  void changeRole(UUID id, Role role, boolean endSessions) {
    jdbc.update(
        "update access.account set role = ?, session_version = session_version + ? where id = ?",
        role.name(),
        endSessions ? 1 : 0,
        id);
  }

  /**
   * Google vouches for the email. Linking ends the account's other sessions, the caller saves the
   * new one afterwards.
   *
   * @param dropPassword for an email that nobody had proved, whose password a stranger may have set
   */
  void linkGoogle(UUID id, String subject, boolean dropPassword) {
    jdbc.update(
        """
        update access.account
           set google_subject = ?, email_verified = true,
               password_hash = case when ? then null else password_hash end,
               session_version = session_version + 1
         where id = ?\
        """,
        subject,
        dropPassword,
        id);
  }

  void markVerified(UUID id) {
    jdbc.update("update access.account set email_verified = true where id = ?", id);
  }

  void rename(UUID id, String name) {
    jdbc.update("update access.account set display_name = ? where id = ?", name, id);
  }

  void signedIn(UUID id, Instant at) {
    jdbc.update(
        "update access.account set last_sign_in_at = ? where id = ?", Timestamp.from(at), id);
  }

  void delete(UUID id) {
    jdbc.update("delete from access.account where id = ? and not owner", id);
  }

  Optional<Grant> grant(String email) {
    return jdbc
        .query(
            "select email, granted_by, granted_at from access.admin_grant where email = ?",
            (row, _) -> grant(row),
            email)
        .stream()
        .findFirst();
  }

  List<Grant> grants() {
    return jdbc.query(
        "select email, granted_by, granted_at from access.admin_grant order by granted_at",
        (row, _) -> grant(row));
  }

  void saveGrant(Grant grant) {
    jdbc.update(
        """
        insert into access.admin_grant (email, granted_by, granted_at) values (?, ?, ?)
        on conflict (email) do nothing\
        """,
        grant.email(),
        grant.grantedBy(),
        Timestamp.from(grant.grantedAt()));
  }

  boolean deleteGrant(String email) {
    return jdbc.update("delete from access.admin_grant where email = ?", email) > 0;
  }

  void recordChange(String email, String change, String byWhom, Instant at) {
    jdbc.update(
        "insert into access.admin_change (email, change, by_whom, at) values (?, ?, ?, ?)",
        email,
        change,
        byWhom,
        Timestamp.from(at));
  }

  /** Oldest first. */
  List<String> changes(String email) {
    return jdbc.queryForList(
        "select change from access.admin_change where email = ? order by id", String.class, email);
  }

  void saveConfirmation(String tokenHash, UUID accountId, String email, Instant expiresAt) {
    jdbc.update("delete from access.email_confirmation where account_id = ?", accountId);
    jdbc.update(
        "insert into access.email_confirmation (token_hash, account_id, email, expires_at)"
            + " values (?, ?, ?, ?)",
        tokenHash,
        accountId,
        email,
        Timestamp.from(expiresAt));
  }

  /** Takes the link, so that it works once. Empty if it is unknown or has expired. */
  Optional<UUID> takeConfirmation(String tokenHash, Instant now) {
    return jdbc
        .query(
            """
            delete from access.email_confirmation c
             using access.account a
             where c.token_hash = ? and a.id = c.account_id
             returning c.account_id, c.email, c.expires_at, a.email as current\
            """,
            (row, _) ->
                row.getTimestamp("expires_at").toInstant().isAfter(now)
                        && row.getString("email").equals(row.getString("current"))
                    ? row.getObject("account_id", UUID.class)
                    : null,
            tokenHash)
        .stream()
        .filter(id -> id != null)
        .findFirst();
  }

  /** When the account last asked for a link to set a new password, if it has one now. */
  Optional<Instant> resetAskedAt(UUID accountId) {
    return jdbc
        .query(
            "select created_at from access.password_reset where account_id = ?",
            (row, _) -> row.getTimestamp("created_at").toInstant(),
            accountId)
        .stream()
        .findFirst();
  }

  /** Replaces the account's earlier link, so that only the newest works. */
  void saveReset(
      String tokenHash, UUID accountId, String email, Instant createdAt, Instant expiresAt) {
    jdbc.update("delete from access.password_reset where account_id = ?", accountId);
    jdbc.update(
        "insert into access.password_reset (token_hash, account_id, email, created_at, expires_at)"
            + " values (?, ?, ?, ?, ?)",
        tokenHash,
        accountId,
        email,
        Timestamp.from(createdAt),
        Timestamp.from(expiresAt));
  }

  /** Takes the link, so that it works once. Empty if it is unknown or has expired. */
  Optional<UUID> takeReset(String tokenHash, Instant now) {
    return jdbc
        .query(
            """
            delete from access.password_reset r
             using access.account a
             where r.token_hash = ? and a.id = r.account_id
             returning r.account_id, r.email, r.expires_at, a.email as current\
            """,
            (row, _) ->
                row.getTimestamp("expires_at").toInstant().isAfter(now)
                        && row.getString("email").equals(row.getString("current"))
                    ? row.getObject("account_id", UUID.class)
                    : null,
            tokenHash)
        .stream()
        .filter(id -> id != null)
        .findFirst();
  }

  /**
   * A new password ends every other session of the account, through its fingerprint, and makes
   * every link that sets one worthless.
   *
   * @param proved whether the person showed that the email is theirs, with a link sent to it
   */
  void changePassword(UUID id, String hash, boolean proved) {
    jdbc.update(
        """
        update access.account
           set password_hash = ?, email_verified = email_verified or ?
         where id = ? and not owner\
        """,
        hash,
        proved,
        id);
    jdbc.update("delete from access.password_reset where account_id = ?", id);
    if (proved) {
      jdbc.update("delete from access.email_confirmation where account_id = ?", id);
    }
  }

  private Optional<Account> one(String where, Object... arguments) {
    return jdbc
        .query("select " + COLUMNS + " from access.account " + where, ACCOUNT, arguments)
        .stream()
        .findFirst();
  }

  private static Account account(ResultSet row, int ignored) throws SQLException {
    Timestamp lastSignIn = row.getTimestamp("last_sign_in_at");
    return new Account(
        row.getObject("id", UUID.class),
        row.getString("email"),
        row.getBoolean("email_verified"),
        row.getString("display_name"),
        row.getString("password_hash"),
        row.getString("google_subject"),
        Role.valueOf(row.getString("role")),
        row.getBoolean("owner"),
        row.getString("language"),
        row.getInt("session_version"),
        row.getTimestamp("created_at").toInstant(),
        lastSignIn == null ? null : lastSignIn.toInstant(),
        row.getBoolean("disabled"));
  }

  private static Grant grant(ResultSet row) throws SQLException {
    return new Grant(
        row.getString("email"),
        row.getString("granted_by"),
        row.getTimestamp("granted_at").toInstant());
  }
}
