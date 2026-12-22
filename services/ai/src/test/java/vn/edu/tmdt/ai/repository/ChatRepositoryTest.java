package vn.edu.tmdt.ai.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ChatRepositoryTest {

    @Test
    void conversationIsTitledByItsFirstQuestion() {
        assertThat(ChatRepository.title("  Tour Đà Lạt\n giá bao nhiêu? ")).isEqualTo("Tour Đà Lạt giá bao nhiêu?");
        assertThat(ChatRepository.title(null)).isEqualTo("Cuộc trò chuyện mới");
        String longQuestion = "Tôi muốn tìm một tour du lịch biển cho gia đình bốn người vào dịp nghỉ lễ cuối năm";
        assertThat(ChatRepository.title(longQuestion)).hasSizeLessThanOrEqualTo(60).endsWith("...");
    }
}
