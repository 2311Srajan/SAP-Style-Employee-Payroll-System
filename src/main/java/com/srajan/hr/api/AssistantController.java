package com.srajan.hr.api;

import com.srajan.hr.core.HrAgent;
import com.srajan.hr.core.HrTools;
import com.srajan.hr.data.HrData;
import com.srajan.hr.llm.LlmAgent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AssistantController {
    public record Question(@NotBlank @Size(max = 500) String question) {
    }

    public record Used(String agent, String tool, boolean denied, String source) {
    }

    public record Reply(String answer, String mode, List<Used> steps, List<HrTools.LeaveDraft> drafts) {
    }

    private final HrData data;
    private final Optional<LlmAgent> llm;

    public AssistantController(HrData data, Optional<LlmAgent> llm) {
        this.data = data;
        this.llm = llm;
    }

    @PostMapping("/api/assistant")
    public Reply ask(@Valid @RequestBody Question body, Principal user) {
        HrTools tools = data.toolsFor(user.getName());
        Optional<HrAgent.Answer> written = llm.flatMap(agent -> agent.ask(body.question(), tools));
        HrAgent.Answer answer = written.orElseGet(() -> new HrAgent(tools).ask(body.question()));
        return new Reply(answer.text(), written.isPresent() ? "gemini" : "rules",
                answer.steps().stream().map(s -> new Used(s.agent(), s.tool(), s.result().denied(), s.result().source())).toList(),
                answer.steps().stream().map(s -> s.result().draft()).filter(Objects::nonNull).toList());
    }
}
