package io.github.ltacode.aichatbot.customer;

import java.sql.ResultSet;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CustomerLoginTest {
    @Test void inactiveCustomerCannotLoginEvenWithMatchingBcryptPassword() throws Exception { rejected(false, "Password123"); }
    @Test void activeCustomerCannotLoginWithWrongPassword() throws Exception { rejected(true, "incorrect-password"); }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void rejected(boolean active, String supplied) throws Exception {
        var db=mock(JdbcClient.class);
        var statement=mock(JdbcClient.StatementSpec.class, RETURNS_SELF);
        when(db.sql(anyString())).thenReturn(statement);
        var row=mock(ResultSet.class);
        when(row.getObject("id",UUID.class)).thenReturn(UUID.randomUUID());
        when(row.getString("full_name")).thenReturn("Nguyễn Văn An");
        when(row.getString("username")).thenReturn("an.qa");
        when(row.getString("email")).thenReturn("an@example.test");
        when(row.getBoolean("is_active")).thenReturn(active);
        when(row.getObject(eq("created_at"),eq(OffsetDateTime.class))).thenReturn(OffsetDateTime.now());
        when(row.getObject(eq("updated_at"),eq(OffsetDateTime.class))).thenReturn(OffsetDateTime.now());
        when(row.getString("password_hash")).thenReturn(new BCryptPasswordEncoder(4).encode("Password123"));
        when(statement.query(any(RowMapper.class))).thenAnswer(call -> {
            RowMapper mapper=call.getArgument(0);
            var query=mock(JdbcClient.MappedQuerySpec.class);
            Object mapped=mapper.mapRow(row,0);
            when(query.optional()).thenReturn(Optional.of(mapped));
            return query;
        });
        var service=new CustomerAuthService(db);
        assertThatThrownBy(() -> service.login("an.qa",supplied,null)).isInstanceOf(CustomerAuthService.BadCredentials.class);
        verify(db,times(1)).sql(anyString()); // No session insert/revoke after rejected credentials.
    }
}
