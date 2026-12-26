package com.hemasundar.utils;


import com.hemasundar.technical.ScreeningResult;
import com.hemasundar.config.properties.TelegramConfig;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.dto.Trade;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Spring-managed service for sending alerts to Telegram via the Bot API using {@link RestClient}.
 * Acts purely as message transport; upstream DTOs provide formatted alert text.
 */
@Slf4j
@Component
public class TelegramUtils {

    private static final String TELEGRAM_API_BASE = "https://api.telegram.org/bot";
    private static final int MAX_MESSAGE_LENGTH = 4000;

    private final TelegramConfig telegramConfig;
    private final RestClient restClient;

    /**
     * Initializes Telegram transport with default {@link JdkClientHttpRequestFactory} HTTP client.
     *
     * @param telegramConfig Telegram bot token and chat ID settings
     */
    @Autowired
    public TelegramUtils(TelegramConfig telegramConfig) {
        this(telegramConfig, RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()));
    }

    /**
     * Package-private constructor allowing a custom {@link RestClient.Builder} (used by tests); HTTP error statuses are not thrown.
     */
    TelegramUtils(TelegramConfig telegramConfig, RestClient.Builder restClientBuilder) {
        this.telegramConfig = telegramConfig;
        this.restClient = restClientBuilder
                .defaultStatusHandler(HttpStatusCode::isError, (req, res) -> {})
                .build();
    }

    /**
     * Sends a text message to the configured Telegram chat, splitting long messages
     * cleanly along newline or whitespace boundaries.
     *
     * @param message alert text to send
     * @return {@code true} if all message chunks were sent or logged when disabled
     */
    public boolean sendMessage(String message) {
        Boolean telegramEnabled = telegramConfig.getEnabled();
        if (Boolean.FALSE.equals(telegramEnabled) || telegramEnabled == null) {
            log.debug("[TELEGRAM DISABLED] Message would be sent:\n{}", message);
            return true;
        }

        String botToken = telegramConfig.getBotToken();
        String chatId = telegramConfig.getChatId();

        if (StringUtils.isBlank(botToken) || StringUtils.isBlank(chatId)) {
            log.warn("Telegram not configured. Set telegram.bot-token and telegram.chat-id in application.properties");
            log.debug("[TELEGRAM] Message:\n{}", message);
            return false;
        }

        List<String> messageParts = splitMessage(message, MAX_MESSAGE_LENGTH);
        boolean allSuccess = true;

        for (int i = 0; i < messageParts.size(); i++) {
            String part = messageParts.get(i);
            if (messageParts.size() > 1) {
                part = String.format("(%d/%d)\n%s", i + 1, messageParts.size(), part);
            }

            if (!sendSingleMessage(botToken, chatId, part)) {
                allSuccess = false;
            }

            if (i < messageParts.size() - 1) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        return allSuccess;
    }

    /**
     * Sends formatted strategy trade alerts grouped by symbol and expiration date.
     *
     * @param result strategy execution result containing trade details
     */
    public void sendTradeAlerts(StrategyResult result) {
        if (result == null || CollectionUtils.isEmpty(result.getTrades())) {
            return;
        }

        var tradesByKey = new LinkedHashMap<String, List<Trade>>();
        for (Trade trade : result.getTrades()) {
            String key = trade.getSymbol() + "_" + trade.getExpiryDate();
            tradesByKey.computeIfAbsent(key, k -> new ArrayList<>()).add(trade);
        }

        for (var entry : tradesByKey.entrySet()) {
            List<Trade> trades = entry.getValue();
            Trade firstTrade = trades.get(0);

            StringBuilder message = new StringBuilder();
            message.append("<b>📊 ").append(result.getStrategyName()).append("</b>\n");
            message.append("<b>💰 ").append(firstTrade.getSymbol()).append(" @ $")
                    .append(String.format("%.2f", firstTrade.getUnderlyingPrice())).append("</b>\n");
            message.append("<b>📅 Expiry: ").append(formatExpiryDate(firstTrade.getExpiryDate()))
                    .append(" (").append(firstTrade.getDte()).append(" DTE)</b>\n");
            message.append("━━━━━━━━━━━━━━━━━━━━\n\n");

            int tradeNum = 1;
            for (Trade trade : trades) {
                message.append("<b>Trade ").append(tradeNum++).append(":</b>\n");
                message.append(trade.getTradeDetails());
                message.append("\n\n");
            }

            sendMessage(message.toString());
        }
    }

    /**
     * Sends technical screening summary alerts to Telegram.
     *
     * @param screenerName display name of the executed screener
     * @param results      matching security screening results
     */
    public void sendTechnicalScreenerAlert(
            String screenerName, List<ScreeningResult> results) {
        if (CollectionUtils.isEmpty(results)) {
            return;
        }

        StringBuilder message = new StringBuilder();
        message.append("<b>🔍 ").append(screenerName).append("</b>\n");
        message.append("<b>Found ").append(results.size()).append(" stocks matching criteria</b>\n");
        message.append("━━━━━━━━━━━━━━━━━━━━\n\n");

        for (ScreeningResult result : results) {
            message.append("<b>").append(result.getSymbol()).append("</b>\n");
            message.append(result.getFormattedSummary());
            message.append("\n");
        }

        sendMessage(message.toString());
    }

    /**
     * Posts one message chunk to the Telegram {@code sendMessage} endpoint with HTML parse mode.
     *
     * @return {@code true} if Telegram responded with HTTP 200; {@code false} on any other status or exception
     */
    private boolean sendSingleMessage(String botToken, String chatId, String message) {
        try {
            Map<String, String> payload = Map.of(
                    "chat_id", chatId,
                    "text", escapeHtml(message),
                    "parse_mode", "HTML");
            ResponseEntity<String> response = restClient.post()
                    .uri(TELEGRAM_API_BASE + botToken + "/sendMessage")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toEntity(String.class);

            if (response.getStatusCode().value() == 200) {
                log.info("Telegram message sent successfully");
                return true;
            }
            log.warn("Failed to send Telegram message: {} - {}", response.getStatusCode(), response.getBody());
            return false;
        } catch (Exception e) {
            log.error("Error sending Telegram message", e);
            return false;
        }
    }

    /**
     * Splits a message into chunks no longer than {@code maxLength}, preferring paragraph, line, then word boundaries.
     *
     * @return list of chunks; a single (possibly empty) element when no split is needed
     */
    static List<String> splitMessage(String message, int maxLength) {
        if (message == null || message.length() <= maxLength) {
            return List.of(message == null ? "" : message);
        }

        List<String> parts = new ArrayList<>();
        String remaining = message;

        while (!remaining.isEmpty()) {
            if (remaining.length() <= maxLength) {
                parts.add(remaining);
                break;
            }

            int splitPoint = findSplitPoint(remaining, maxLength);
            parts.add(remaining.substring(0, splitPoint).trim());
            remaining = remaining.substring(splitPoint).trim();
        }

        return parts;
    }

    /**
     * Finds the best split index at or before {@code maxLength}: last blank line, newline or space in the second half of the window, else {@code maxLength}.
     */
    private static int findSplitPoint(String text, int maxLength) {
        int doubleNewline = text.lastIndexOf("\n\n", maxLength);
        if (doubleNewline > maxLength / 2) {
            return doubleNewline + 2;
        }

        int singleNewline = text.lastIndexOf("\n", maxLength);
        if (singleNewline > maxLength / 2) {
            return singleNewline + 1;
        }

        int space = text.lastIndexOf(" ", maxLength);
        if (space > maxLength / 2) {
            return space + 1;
        }

        return maxLength;
    }

    /** Trims an ISO date/timestamp to {@code yyyy-MM-dd}; returns {@code "Unknown"} when blank. */
    private static String formatExpiryDate(String isoDate) {
        if (StringUtils.isBlank(isoDate)) {
            return "Unknown";
        }
        return isoDate.length() >= 10 ? isoDate.substring(0, 10) : isoDate;
    }

    /**
     * Escapes {@code &}, {@code <} and {@code >} for Telegram HTML mode while preserving {@code <b>} / {@code </b>} tags.
     */
    static String escapeHtml(String text) {
        return text.replace("&", "&amp;")
                .replace("<b>", "§BOLD_START§")
                .replace("</b>", "§BOLD_END§")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("§BOLD_START§", "<b>")
                .replace("§BOLD_END§", "</b>");
    }
}
