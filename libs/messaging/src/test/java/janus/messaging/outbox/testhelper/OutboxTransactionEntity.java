package janus.messaging.outbox.testhelper;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = OutboxTransactionEntity.TABLE_NAME)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxTransactionEntity {

    public static final String TABLE_NAME = "outbox_test_change";

    @Id
    private UUID id;

    public OutboxTransactionEntity(UUID id) {
        this.id = id;
    }
}
