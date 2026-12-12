package com.expressai.web.demo;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.DemoRequestRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.DemoRequest;
import com.expressai.domain.valuetype.Email;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/demo-requests")
public class DemoRequestController {

  private final DemoRequestRepository demoRequests;
  private final IdGenerator ids;
  private final Clock clock;

  public DemoRequestController(
      DemoRequestRepository demoRequests, IdGenerator ids, Clock clock) {
    this.demoRequests = demoRequests;
    this.ids = ids;
    this.clock = clock;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public DemoRequestResponse submit(@Valid @RequestBody SubmitRequest request) {
    DemoRequest saved = demoRequests.save(DemoRequest.submit(
        ids.newId(), request.name(), Email.of(request.email()), request.message(), clock.now()));
    return new DemoRequestResponse(
        saved.id(), saved.name(), saved.email().value(), saved.message().orElse(null));
  }

  public record SubmitRequest(
      @NotBlank String name,
      @NotBlank @jakarta.validation.constraints.Email String email,
      String message) {}

  public record DemoRequestResponse(String id, String name, String email, String message) {}
}
