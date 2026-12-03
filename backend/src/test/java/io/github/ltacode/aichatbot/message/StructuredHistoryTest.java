package io.github.ltacode.aichatbot.message;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;

class StructuredHistoryTest {
    final ObjectMapper json=new ObjectMapper();
    Message message(SenderType sender) { var m=new Message();m.setSenderType(sender);m.setSequenceNo(2L);m.setContent("Nội dung cũ <script>literal</script>");return m; }
    static BotResponseMetadata metadata() { return new BotResponseMetadata(1,"GENERAL",List.of(),List.of(new BotResponseMetadata.QuickReply("Áo thun","Tìm áo thun")),null); }
    @ParameterizedTest @ValueSource(strings={"BOT","CUSTOMER","STAFF","SYSTEM"})
    void oldMessagesRemainTextOnly(String sender) {
        var dto=CustomerMessageResponse.from(message(SenderType.valueOf(sender)));
        assertThat(dto.content()).isEqualTo("Nội dung cũ <script>literal</script>");assertThat(dto.suggestedProducts()).isNull();
    }
    @Test void sharedGuestCustomerStaffDtoKeepsTypedActionsAndLegacyStrings() {
        var m=message(SenderType.BOT);m.setResponseMetadata(metadata().toJson());var dto=CustomerMessageResponse.from(m);
        assertThat(dto.content()).isEqualTo(m.getContent());assertThat(dto.metadataVersion()).isEqualTo(1);
        assertThat(dto.quickReplies()).containsExactly("Tìm áo thun");assertThat(dto.quickReplyActions()).containsExactly(new BotResponseMetadata.QuickReply("Áo thun","Tìm áo thun"));
    }
    @ParameterizedTest @ValueSource(strings={"{}","[]","{\"version\":99}","{\"version\":1,\"replyKind\":\"PRODUCT\",\"suggestedProducts\":[{}],\"quickReplies\":[]}"})
    void invalidMetadataFallsBackToOriginalText(String raw) throws Exception {
        var m=message(SenderType.BOT);m.setResponseMetadata(json.readTree(raw));var dto=CustomerMessageResponse.from(m);
        assertThat(dto.content()).isEqualTo(m.getContent());assertThat(dto.metadataVersion()).isNull();
    }
    @Test void nonBotCannotExposeInjectedMetadata() {
        var m=message(SenderType.CUSTOMER);m.setResponseMetadata(metadata().toJson());assertThat(CustomerMessageResponse.from(m).quickReplyActions()).isNull();
    }
}
