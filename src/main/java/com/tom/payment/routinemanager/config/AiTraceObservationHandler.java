package com.tom.payment.routinemanager.config;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.observation.ChatModelObservationContext;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.observation.ToolCallingObservationContext;
import org.springframework.stereotype.Component;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;

/** Logs every Spring AI model round trip and tool call to the "ai.trace" logger (see {@link AiTrace}). */
@Component
public class AiTraceObservationHandler implements ObservationHandler<Observation.Context> {

    private static final String START = "aiTraceStartNanos";

    @Override
    public boolean supportsContext(Observation.Context ctx) {
        return AiTrace.on() && (ctx instanceof ChatModelObservationContext || ctx instanceof ToolCallingObservationContext);
    }

    @Override
    public void onStart(Observation.Context ctx) {
        ctx.put(START, System.nanoTime());
        if (ctx instanceof ChatModelObservationContext chat) {
            Prompt prompt = chat.getRequest();
            String model = prompt.getOptions() == null ? "?" : prompt.getOptions().getModel();
            String tools = "";
            if (prompt.getOptions() instanceof ToolCallingChatOptions o && o.getToolCallbacks() != null && !o.getToolCallbacks().isEmpty()) {
                tools = " · tools=" + o.getToolCallbacks().stream()
                        .map(cb -> cb.getToolDefinition().name()).collect(Collectors.toList());
            }
            String messages = prompt.getInstructions().stream().map(AiTraceObservationHandler::format)
                    .collect(Collectors.joining("\n\n"));
            AiTrace.log("LLM", "request · model=" + model + tools, messages);
        }
    }

    @Override
    public void onStop(Observation.Context ctx) {
        long ms = (System.nanoTime() - ctx.<Long>getOrDefault(START, System.nanoTime())) / 1_000_000;
        if (ctx instanceof ChatModelObservationContext chat) {
            if (chat.getError() != null) {
                AiTrace.log("LLM", "failed · " + ms + " ms", chat.getError().toString());
                return;
            }
            ChatResponse response = chat.getResponse();
            String tokens = "";
            if (response != null && response.getMetadata() != null && response.getMetadata().getUsage() != null) {
                var usage = response.getMetadata().getUsage();
                tokens = " · tokens in=" + usage.getPromptTokens() + " out=" + usage.getCompletionTokens();
            }
            String body = response == null || response.getResult() == null ? null : format(response.getResult().getOutput());
            AiTrace.log("LLM", "response · " + ms + " ms" + tokens, body);
        } else if (ctx instanceof ToolCallingObservationContext tool) {
            String body = "args: " + tool.getToolCallArguments() + "\nresult: " + tool.getToolCallResult()
                    + (tool.getError() != null ? "\nerror: " + tool.getError() : "");
            AiTrace.log("TOOL", tool.getToolDefinition().name() + " · " + ms + " ms", body);
        }
    }

    private static String format(Message m) {
        if (m instanceof AssistantMessage a && a.hasToolCalls()) {
            StringBuilder sb = new StringBuilder();
            if (a.getText() != null && !a.getText().isBlank()) {
                sb.append("ASSISTANT:\n").append(a.getText().indent(2)).append('\n');
            }
            sb.append("ASSISTANT → tool calls:");
            a.getToolCalls().forEach(c -> sb.append("\n  ").append(c.name()).append(' ').append(c.arguments()));
            return sb.toString();
        }
        if (m instanceof ToolResponseMessage t) {
            return t.getResponses().stream().map(r -> "TOOL RESULT " + r.name() + ":\n  " + r.responseData())
                    .collect(Collectors.joining("\n"));
        }
        return m.getMessageType() + ":\n" + (m.getText() == null ? "" : m.getText()).indent(2).stripTrailing();
    }
}
