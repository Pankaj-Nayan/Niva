package com.niva.backend.shared.crypto;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Component;

/**
 * Migration V21: encrypts what was stored as plain text before. In Java because the key is not in the
 * database. Values that are encrypted already are left alone. Like every merged migration, this one
 * must not change any more.
 */
@Component
public class EncryptPatientData implements JavaMigration {

	private static final int BATCH_SIZE = 500;

	private static final Map<String, List<String>> COLUMNS = new LinkedHashMap<>();

	static {
		COLUMNS.put("patients", List.of("email", "date_of_birth", "gender", "notes"));
		COLUMNS.put("appointments", List.of("reason", "cancel_reason"));
		COLUMNS.put("receptionist_sessions", List.of("handoff_reason"));
		COLUMNS.put("receptionist_messages", List.of("content"));
		COLUMNS.put("receptionist_callbacks", List.of("question"));
		COLUMNS.put("notifications", List.of("recipient", "variables"));
	}

	private final Encryption encryption;

	EncryptPatientData(Encryption encryption) {
		this.encryption = encryption;
	}

	@Override
	public MigrationVersion getVersion() {
		return MigrationVersion.fromVersion("21");
	}

	@Override
	public String getDescription() {
		return "encrypt patient data";
	}

	@Override
	public Integer getChecksum() {
		return null;
	}

	@Override
	public boolean canExecuteInTransaction() {
		return true;
	}

	@Override
	public void migrate(Context context) {
		encryptAll(new JdbcTemplate(new SingleConnectionDataSource(context.getConnection(), true)));
	}

	void encryptAll(JdbcTemplate jdbc) {
		COLUMNS.forEach((table, columns) -> columns.forEach(column -> encrypt(jdbc, table, column)));
	}

	private void encrypt(JdbcTemplate jdbc, String table, String column) {
		String select = "select id, " + column + " as value from " + table + " where " + column
				+ " is not null and id > ? order by id limit " + BATCH_SIZE;
		String update = "update " + table + " set " + column + " = ? where id = ?";
		byte[] last = new byte[0];
		List<Row> rows;
		do {
			rows = jdbc.query(select, (result, number) -> new Row(result.getBytes("id"), result.getString("value")),
					last);
			List<Object[]> changes = rows.stream()
				.filter(row -> !this.encryption.isEncrypted(row.value(), table + "." + column))
				.map(row -> new Object[] { this.encryption.encrypt(row.value(), table + "." + column), row.id() })
				.toList();
			jdbc.batchUpdate(update, changes);
			last = rows.isEmpty() ? last : rows.getLast().id();
		}
		while (rows.size() == BATCH_SIZE);
	}

	private record Row(byte[] id, String value) {

		@Override
		public String toString() {
			return "Row[***]";
		}

	}

}
