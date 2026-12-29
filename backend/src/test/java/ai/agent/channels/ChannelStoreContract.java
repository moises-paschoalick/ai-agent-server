package ai.agent.channels;

import ai.agent.media.MediaKind;
import ai.agent.media.MediaStore;
import ai.agent.common.Page;
import ai.agent.errors.ValidationException;
import ai.agent.memory.ConversationStore;
import ai.agent.runs.RunStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What every {@link ChannelStore} does, whatever the storage. Threads are created in {@link #conversations()}. */
public abstract class ChannelStoreContract {

    protected ChannelStore store;
    private final Channel channel = channel("chn_1", 10);

    /** An empty store, with {@link #conversations()} emptied too. */
    protected abstract ChannelStore fresh();

    protected abstract ConversationStore conversations();

    protected abstract MediaStore media();

    @BeforeEach
    void open() {
        store = fresh();
        store.saveChannel(channel);
    }

    static Channel channel(String id, long botId) {
        return new Channel(id, 1, "Canal", botId, "bot" + botId, "cifrado", "asst_1", "-100", "recusa", "falha", false, true,
                new MediaSettings("openai:a", "x:b", MediaSettings.AudioReply.ON_AUDIO, "openai:c", "nova", true, true), false, ChannelType.TELEGRAM, null, null);
    }

    private ChannelMessage receive(String id, long updateId, String contact) {
        ChannelMessage message = ChannelMessage.received(id, channel, updateId, contact, "Ana", "oi", null, 100);
        assertThat(store.receive(message)).isTrue();
        return message;
    }

    private void finish(String id, long at) {
        store.update(id, m -> m.withFinishedAt(at));
    }

    private String receiveWithFile(String id, long updateId, String threadId) {
        receive(id, updateId, "1");
        String file = media().save(threadId, MediaKind.AUDIO, "audio/ogg", new byte[] {1}).id();
        store.update(id, m -> m.withThreadId(threadId).withMediaId(file));
        return file;
    }

    @Test
    void webChannelsHaveNoBotAndDoNotConflict() {
        Channel web = new Channel("chn_w1", 1, "Web", 0, null, null, "asst_1", null, "recusa", "falha", false, false,
                MediaSettings.NONE, true, ChannelType.WEB, null, new WebSettings("Oi", List.of("Prazo", "Trocas"), true, List.of("https://loja.example"), true, 5, null, 100));
        store.saveChannel(web);
        store.saveChannel(web.withId("chn_w2"));
        assertThat(store.receive(ChannelMessage.received("chm_w1", web, 77, "vis_1", "Visitor", "oi", null, 100))).isTrue();

        Channel read = store.channel("chn_w1").orElseThrow();
        assertThat(read.isWebChannel()).isTrue();
        assertThat(read.web().starterPrompts()).containsExactly("Prazo", "Trocas");
        assertThat(read.web().quickReplies()).isTrue();
        assertThat(read.web().allowedOrigins()).containsExactly("https://loja.example");
        assertThat(read.web().messagesPerMinutePerIp()).isEqualTo(5);
        assertThat(read.web().messagesPerHourPerVisitor()).isNull();
        assertThat(store.channel("chn_w2")).isPresent();
        assertThat(store.channel(channel.id()).orElseThrow().type()).isEqualTo(ChannelType.TELEGRAM);
    }

    @Test
    void theKeptFileIsDeletedWithItsMessage() {
        String thread = conversations().create();
        String old = receiveWithFile("chm_1", 1, thread);
        String recent = receiveWithFile("chm_2", 2, thread);
        String ofTheChat = media().save(thread, MediaKind.IMAGE, "image/png", new byte[] {2}).id();
        finish("chm_1", 10);
        finish("chm_2", 30);

        assertThat(store.deleteFinishedBefore(20)).isEqualTo(1);
        assertThat(media().find(old)).isEmpty();
        assertThat(media().find(recent)).isPresent();

        assertThat(store.deleteChannel("chn_1")).isTrue();
        assertThat(media().find(recent)).isEmpty();
        assertThat(media().find(ofTheChat)).isPresent();
        assertThat(conversations().exists(thread)).isTrue();
    }

    @Test
    void channelsKeepTheirOrderWhenReplaced() {
        store.saveChannel(channel("chn_2", 20));
        store.saveChannel(channel.withName("Novo").withActive(true));

        assertThat(store.channels()).extracting(Channel::id).containsExactly("chn_1", "chn_2");
        assertThat(store.channel("chn_1")).contains(channel.withName("Novo").withActive(true));
        assertThat(store.channel("chn_none")).isEmpty();
        assertThat(store.deleteChannel("chn_none")).isFalse();
    }

    @Test
    void theSameUpdateIsStoredOnce() {
        receive("chm_1", 7, "1");

        assertThat(store.receive(ChannelMessage.received("chm_2", channel, 7, "1", "Ana", "oi", null, 100))).isFalse();
        assertThat(store.receive(ChannelMessage.received("chm_3", channel.withBotId(11), 7, "1", "Ana", "oi", null, 100))).isTrue();
        assertThat(store.receive(ChannelMessage.received("chm_4", channel("chn_gone", 30), 8, "1", "Ana", "oi", null, 100))).isFalse();
        assertThat(store.unfinished()).extracting(ChannelMessage::id).containsExactly("chm_1", "chm_3");
    }

    @Test
    void queueOfEachContactInOrder() {
        ChannelMessage first = receive("chm_1", 1, "1");
        receive("chm_2", 2, "2");
        ChannelMessage last = receive("chm_3", 3, "1");

        assertThat(store.nextPending("chn_1", "1")).contains(first);
        assertThat(store.hasNewer(first)).isTrue();
        assertThat(store.hasNewer(last)).isFalse();
        finish("chm_1", 200);
        assertThat(store.nextPending("chn_1", "1")).contains(last);
        finish("chm_3", 200);
        assertThat(store.nextPending("chn_1", "1")).isEmpty();
        assertThat(store.unfinished()).extracting(ChannelMessage::id).containsExactly("chm_2");
    }

    @Test
    void everyFieldRoundTripsAndAFailedChangeIsDiscarded() {
        String thread = conversations().create();
        receive("chm_1", 1, "1");
        ChannelMessage full = new ChannelMessage("chm_1", "chn_1", 10, 1, "1", "Ana", "oi", 100, thread, "msg_1",
                ChannelMessage.Inbound.ACCEPTED, "e1", 2, "run_1", RunStatus.FAILED, "e2", ChannelMessage.Output.FAILED, "e3", 3, true, 300L,
                new ChannelMessage.Media(MediaKind.AUDIO, "file", "audio/ogg", 10L, 4, null), true, ChannelMessage.Audio.FAILED, "sem voz", null, "wamid.1");

        assertThat(store.update("chm_1", m -> full)).contains(full);
        assertThat(store.message("chm_1")).contains(full);
        assertThatThrownBy(() -> store.update("chm_1", m -> {
            throw new ValidationException("no");
        })).isInstanceOf(ValidationException.class);
        assertThat(store.message("chm_1")).contains(full);
        assertThat(store.update("chm_none", m -> m)).isEmpty();
    }

    @Test
    void pagesNewestFirst() {
        for (int i = 1; i <= 5; i++) {
            receive("chm_" + i, i, "1");
        }

        Page<ChannelMessage> first = store.messages("chn_1", 2, null);
        assertThat(first.data()).extracting(ChannelMessage::id).containsExactly("chm_5", "chm_4");
        assertThat(first.hasMore()).isTrue();
        Page<ChannelMessage> last = store.messages("chn_1", 3, first.lastId());
        assertThat(last.data()).extracting(ChannelMessage::id).containsExactly("chm_3", "chm_2", "chm_1");
        assertThat(last.hasMore()).isFalse();
        assertThat(store.messages("chn_none", 2, null).data()).isEmpty();
        assertThatThrownBy(() -> store.messages("chn_1", 2, "chm_none")).isInstanceOf(ValidationException.class);
    }

    @Test
    void contactsAndMessagesFollowTheThread() {
        String thread = conversations().create();
        receive("chm_1", 1, "1");
        store.setContactThread("chn_1", "1", thread);
        store.update("chm_1", m -> m.withThreadId(thread));
        assertThat(store.contact("chn_1", "1")).contains(new ChannelContact("chn_1", "1", "Ana", thread));

        conversations().delete(thread);

        assertThat(store.contact("chn_1", "1")).contains(new ChannelContact("chn_1", "1", "Ana", null));
        assertThat(store.message("chm_1")).isEmpty();
        assertThat(store.messages("chn_1", 10, null).data()).isEmpty();
        assertThat(store.update("chm_1", m -> m)).isEmpty();
    }

    @Test
    void theSamePersonHasAThreadPerChannel() {
        Channel other = channel("chn_2", 20);
        store.saveChannel(other);
        receive("chm_1", 1, "1");
        assertThat(store.receive(ChannelMessage.received("chm_2", other, 1, "1", "Ana", "oi", null, 100))).isTrue();
        String thread = conversations().create();
        store.setContactThread("chn_1", "1", thread);

        assertThat(store.contact("chn_1", "1")).get().extracting(ChannelContact::threadId).isEqualTo(thread);
        assertThat(store.contact("chn_2", "1")).get().extracting(ChannelContact::threadId).isNull();

        String second = conversations().create();
        store.setContactThread("chn_2", "1", second);
        store.clearContactThreads("chn_1");
        assertThat(store.contact("chn_1", "1")).get().extracting(ChannelContact::threadId).isNull();
        assertThat(store.contact("chn_2", "1")).get().extracting(ChannelContact::threadId).isEqualTo(second);
    }

    @Test
    void contactsByTheirLastMessage() {
        Channel other = channel("chn_2", 20);
        store.saveChannel(other);
        store.receive(ChannelMessage.received("chm_0", other, 1, "9", "Bia", "oi", null, 100));
        for (String[] m : new String[][] {{"chm_1", "1"}, {"chm_2", "2"}, {"chm_3", "3"}, {"chm_4", "4"}, {"chm_5", "1"}}) {
            receive(m[0], m[0].charAt(4), m[1]);
        }
        // The messages of 2 and 3 expire; the contacts stay, at the end
        finish("chm_2", 10);
        finish("chm_3", 10);
        store.deleteFinishedBefore(20);

        Page<ChannelContact> first = store.contacts("chn_1", 3, null);
        assertThat(first.data()).extracting(ChannelContact::id).containsExactly("1", "4", "2");
        assertThat(first.hasMore()).isTrue();
        Page<ChannelContact> last = store.contacts("chn_1", 3, first.lastId());
        assertThat(last.data()).extracting(ChannelContact::id).containsExactly("3");
        assertThat(last.hasMore()).isFalse();
        assertThat(store.contacts("chn_none", 3, null).data()).isEmpty();
        assertThatThrownBy(() -> store.contacts("chn_1", 3, "9")).isInstanceOf(ValidationException.class);
    }

    @Test
    void aThreadIsLinkedOnlyToAContactWithoutOne() {
        receive("chm_1", 1, "1");
        String first = conversations().create();
        String second = conversations().create();
        assertThat(store.contactsWithThread()).isEmpty();

        assertThat(store.linkThread("chn_1", "1", first)).contains(first);
        assertThat(store.linkThread("chn_1", "1", second)).contains(first);
        assertThat(store.linkThread("chn_1", "none", second)).isEmpty();
        assertThat(store.contactsWithThread()).containsExactly(new ChannelContact("chn_1", "1", "Ana", first));

        conversations().delete(first);
        assertThat(store.contactsWithThread()).isEmpty();
        assertThat(store.contacts("chn_1", 1, null).data()).containsExactly(new ChannelContact("chn_1", "1", "Ana", null));
        assertThat(store.linkThread("chn_1", "1", second)).contains(second);
    }

    @Test
    void knowsWhoWroteInAThread() {
        String thread = conversations().create();
        receive("chm_1", 1, "1");
        assertThat(store.usedByOthers(thread, "2")).isFalse();
        store.update("chm_1", m -> m.withThreadId(thread));

        assertThat(store.usedByOthers(thread, "1")).isFalse();
        assertThat(store.usedByOthers(thread, "2")).isTrue();
    }

    @Test
    void deletingAChannelKeepsTheThreads() {
        String thread = conversations().create();
        receive("chm_1", 1, "1");
        store.setContactThread("chn_1", "1", thread);
        store.update("chm_1", m -> m.withThreadId(thread));

        assertThat(store.deleteChannel("chn_1")).isTrue();

        assertThat(store.channels()).isEmpty();
        assertThat(store.contact("chn_1", "1")).isEmpty();
        assertThat(store.message("chm_1")).isEmpty();
        assertThat(conversations().exists(thread)).isTrue();
    }

    @Test
    void onlyOldFinishedMessagesAreDeleted() {
        List.of(1, 2, 3).forEach(i -> receive("chm_" + i, i, "1"));
        finish("chm_1", 100);
        finish("chm_2", 200);

        assertThat(store.deleteFinishedBefore(200)).isEqualTo(1);
        assertThat(store.messages("chn_1", 10, null).data()).extracting(ChannelMessage::id).containsExactly("chm_3", "chm_2");
    }

    private static Channel whatsApp(String id, String phoneNumberId) {
        return channel(id, 0).withBotUsername(null).withRequiredGroupId(null).withType(ChannelType.WHATSAPP).withWhatsapp(new WhatsAppSettings(
                phoneNumberId, "+55 11 90000-0000", "Loja", "cifrado", "verificar", List.of("5511900000000"), 5L, null));
    }

    @Test
    void whatsAppChannelsHaveNoBotAndLiveTogether() {
        store.saveChannel(whatsApp("chn_w1", "1"));
        store.saveChannel(whatsApp("chn_w2", "2"));
        store.saveChannel(whatsApp("chn_w1", "3"));

        assertThat(store.channel("chn_w1")).contains(whatsApp("chn_w1", "3"));
        assertThat(store.channel("chn_w2")).contains(whatsApp("chn_w2", "2"));
        assertThat(store.channels()).extracting(Channel::type).containsExactly(ChannelType.TELEGRAM, ChannelType.WHATSAPP, ChannelType.WHATSAPP);
    }

    @Test
    void theSameWhatsAppMessageIsStoredOnce() {
        Channel whatsApp = whatsApp("chn_w1", "1");
        store.saveChannel(whatsApp);
        for (String[] each : new String[][] {{"chm_1", "wamid.A", "true"}, {"chm_2", "wamid.A", "false"}, {"chm_3", "wamid.B", "true"}}) {
            assertThat(store.receive(ChannelMessage.received(each[0], whatsApp, WhatsAppWebhookController.updateId(each[1]), "5511", "Ana", "oi",
                    null, 100).withExternalId(each[1]))).isEqualTo(Boolean.valueOf(each[2]));
        }
        assertThat(store.message("chm_1")).map(ChannelMessage::externalId).contains("wamid.A");
        assertThat(store.message("chm_2")).isEmpty();
    }
}
