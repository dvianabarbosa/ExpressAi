package com.expressai.application.service;

import static com.expressai.application.service.support.LinkTokens.sha256Hex;

import com.expressai.application.port.in.ManagerStartUseCase;
import com.expressai.application.port.in.ProvisionBackendUserUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ManagerInvites;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerPool;
import com.expressai.application.port.out.ManagerPool.Line;
import com.expressai.application.port.out.ManagerStarts;
import com.expressai.application.port.out.ManagerStarts.Step;
import com.expressai.application.port.out.ManagerStarts.Waiting;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.service.support.ManagerAllocation;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.ManagerWelcome;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.service.support.PhoneNumbers;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.WhatsappSendException;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Sign-up without the website: a visitor types a phone on the landing page, the free manager number
 * writes to it, and the chat asks for an email. The code mailed there is the only thing that creates
 * the account, gives it the number and links the phone.
 */
@Service
public class ManagerStartService implements ManagerStartUseCase {
  private static final String START = "MANAGER_START:";
  private static final String NOT_ME = "MANAGER_NOT_ME:";
  private static final int STARTS_PER_HOUR = 5;
  /** A day, whichever phones ask: the address may be a stranger's. */
  private static final int MAILS_PER_ADDRESS = 10;
  /** Two bots on one line would answer each other for ever. */
  private static final int REPLIES = 30;
  private static final int REPLIES_BEFORE_YES = 3;
  private static final Pattern EMAIL = Pattern.compile(
      "[A-Za-z0-9._%+'-]{1,64}@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,63}");
  private static final Logger log = Logger.getLogger(ManagerStartService.class.getName());
  private final SecureRandom random = new SecureRandom();
  private final ManagerStarts starts;
  private final ManagerInvites invites;
  private final ManagerPool pool;
  private final ManagerAllocation allocation;
  private final ManagerNumber number;
  private final ManagerLinks links;
  private final BotRepository bots;
  private final UserRepository users;
  private final ProvisionBackendUserUseCase accounts;
  private final ManagerWelcome welcome;
  private final OwnerThreadDelivery delivery;
  private final ManagerLinkService linking;
  private final Clock clock;
  private final String base;

  public ManagerStartService(ManagerStarts starts, ManagerInvites invites, ManagerPool pool,
      ManagerAllocation allocation, ManagerNumber number, ManagerLinks links, BotRepository bots,
      UserRepository users, ProvisionBackendUserUseCase accounts, ManagerWelcome welcome,
      OwnerThreadDelivery delivery, ManagerLinkService linking, Clock clock,
      @Value("${expressai.app.base-url}") String base) {
    this.starts = starts;
    this.invites = invites;
    this.pool = pool;
    this.allocation = allocation;
    this.number = number;
    this.links = links;
    this.bots = bots;
    this.users = users;
    this.accounts = accounts;
    this.welcome = welcome;
    this.delivery = delivery;
    this.linking = linking;
    this.clock = clock;
    this.base = base.replaceFirst("/+$", "");
  }

  /** Without mail nobody could prove an address, so there is no way in from here. */
  @Override public boolean available() {
    return linking.mailAvailable() && (everyone() || pool.configured());
  }

  /** One manager number serves every account of this instance. */
  private boolean everyone() {
    return number.available() && !number.shared();
  }

  private Optional<Line> free() {
    return everyone() ? Optional.of(new Line(number.phoneId(), number.number(), number.wabaId()))
        : pool.free();
  }

  private Optional<Line> ready() {
    return free().filter(line -> welcome.approved(welcome.waba(line), ManagerWelcome.START));
  }

  @Override public boolean hasAccount(String email) {
    try {
      return users.findByEmail(Email.of(email)).isPresent();
    } catch (IllegalArgumentException invalid) {
      return false;
    }
  }

  // Single-instance like the other limits. The address can be forged, so the phone's and the
  // site's daily limits in the database are the real ones.
  private final Map<String, Visits> visits = new ConcurrentHashMap<>();

  private record Visits(Instant until, int count) {}

  private boolean within(int most, String key, Instant until, Instant now) {
    visits.values().removeIf(v -> !v.until().isAfter(now));
    if (visits.size() > 5000) return false;
    return visits.merge(sha256Hex(key), new Visits(until, 1),
        (old, one) -> new Visits(old.until(), old.count() + 1)).count() <= most;
  }

  private void admit(String visitor, Instant now) {
    // Without an address everybody would share one allowance.
    if (visitor != null && !visitor.isBlank()
        && !within(STARTS_PER_HOUR, "visitor:" + visitor, now.plusSeconds(3600), now)) {
      throw new AssistantConflictException("manager_start_busy", "Too many starts.");
    }
  }

  @Override public Result start(String raw, String visitor) {
    if (!available()) throw new AssistantConflictException("manager_unavailable", "Not available.");
    if (raw == null || !raw.strip().matches("[+]?[0-9 ()-]+") || PhoneNumbers.toE164OrNull(raw) == null
        || !PhoneNumbers.digitsOnly(raw).matches("[1-9][0-9]{8,14}")) {
      throw new AssistantConflictException("manager_invalid_phone", "Invalid phone.");
    }
    String phone = PhoneNumbers.digitsOnly(raw);
    Instant now = clock.now();
    admit(visitor, now);
    var opening = number.number().equals(phone) ? new ManagerStarts.Opening(null, null, starts.waiting().isEmpty())
        : starts.open(phone, now);
    if (opening.item() == null) {
      // A customer's or blocked phone gets the answer a new one would get.
      return opening.result() != null ? opening.result()
          : opening.firstInQueue() && ready().isPresent() ? Result.SENT : Result.WAITING;
    }
    // Whoever came first is written to first.
    var line = opening.firstInQueue() ? ready() : Optional.<Line>empty();
    if (line.isPresent()) return send(opening.item(), line.get());
    if (opening.firstInQueue()) allocation.visitorWaiting();
    return Result.WAITING;
  }

  @Scheduled(fixedDelay = 60000)
  public void tick() {
    var queue = starts.waiting();
    if (queue.isEmpty()) return;
    var line = ready();
    // One number is one customer: the next in the queue waits until this one had their hour.
    if (line.isEmpty() || (!everyone() && starts.courting(line.get().phoneId(), clock.now()))) return;
    for (Waiting next : queue) {
      try {
        send(next, line.get());
        return;
      } catch (AssistantConflictException refused) {
        // The day's sends are used up. Only this phone's own limit lets the next one pass.
        if (!"manager_phone_limit".equals(refused.code())) return;
        starts.end(next.phone());
      } catch (RuntimeException failure) {
        log.warning("[manager-start] tick failed id=" + next.id());
        return;
      }
    }
  }

  private Result send(Waiting item, Line line) {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    if (!starts.claim(item, line.phoneId(), sha256Hex(token), clock.now())) return Result.WAITING;
    long send = -item.id();
    try {
      String id = delivery.invitation(line.phoneId(), item.phone(), new TemplateMessage(ManagerWelcome.START,
          ManagerWelcome.LANGUAGE, List.of(), List.of(), List.of(START + token, NOT_ME + token)));
      if (id != null && !id.isBlank()) invites.accepted(send, sha256Hex(id));
    } catch (WhatsappSendException failure) {
      log.warning("[manager-start] id=" + item.id() + " status=" + failure.httpStatus()
          + " code=" + failure.metaCode());
      if (ManagerInviteService.refusal(failure)) {
        invites.refused(send, ManagerInviteService.reason(failure));
        return Result.FAILED;
      }
    } catch (RuntimeException uncertain) {
      // The request may have reached Meta. Never release or repeat this claim.
      log.warning("[manager-start] uncertain id=" + item.id());
    }
    return Result.SENT;
  }

  static boolean button(String action) {
    return action != null && action.startsWith(START);
  }

  void tap(String receiver, String phone, String action, Instant now) {
    String token = action.substring(START.length());
    if (!token.matches("[A-Za-z0-9_-]{43}")) return;
    starts.join(receiver, phone, sha256Hex(token), now);
    starts.step(receiver, phone, now).filter(s -> starts.reply(s.id(), REPLIES))
        .ifPresent(s -> delivery.fixed(receiver, phone, s.invited() ? pressNewest()
            : s.codeSent() ? "Escribe aquí el código que hemos enviado a tu email, o escribe otra vez tu email.\n"
                + "Type the code we emailed you here, or type your email again." : askEmail()));
  }

  /** A code typed before the button is pressed is for something else, such as the dashboard's. */
  boolean talking(String receiver, String phone, String text, Instant now) {
    return starts.step(receiver, phone, now)
        .filter(s -> !s.invited() || !ManagerLinkService.holdsCode(text)).isPresent();
  }

  private static String pressNewest() {
    return "Pulsa «Sí, empezar» en nuestro mensaje más reciente y seguimos.\n"
        + "Tap «Sí, empezar» in our newest message to go on.";
  }

  private static String askEmail() {
    return "¡Genial! ¿Cuál es tu email? Te enviaremos un código para crear tu cuenta. Al seguir aceptas"
        + " nuestros términos y la política de privacidad de la web.\n\n"
        + "Great! What's your email? We'll send you a code to create your account. By going on you accept"
        + " the terms and privacy policy on our website.";
  }

  void answer(String receiver, String phone, String text, Instant now, Instant inbound) {
    Step step = starts.step(receiver, phone, now).orElse(null);
    if (step == null || !starts.reply(step.id(), step.invited() ? REPLIES_BEFORE_YES : REPLIES)) return;
    String said = text == null ? "" : text;
    if (step.invited()) {
      delivery.fixed(receiver, phone, pressNewest());
      return;
    }
    var email = EMAIL.matcher(said);
    if (email.find() && email.group().length() <= 191) {
      mail(step, receiver, phone, Email.of(email.group()).value(), now);
      return;
    }
    if (!step.codeSent()) {
      delivery.fixed(receiver, phone, "Escribe tu email, por ejemplo ana@negocio.com.\n"
          + "Type your email, for example ana@business.com.");
      return;
    }
    var proven = ManagerLinkService.codes(said).stream()
        .map(code -> starts.prove(step.id(), ManagerLinkService.mailedHash(phone, code), now))
        .flatMap(Optional::stream).findFirst();
    if (proven.isEmpty()) {
      delivery.fixed(receiver, phone, "Ese no es el código, o ha caducado. Revisa el email (también en spam),"
          + " o escribe otra vez tu email y te enviamos otro.\n"
          + "That isn't the code, or it has expired. Check your email (spam too), or type your email again"
          + " for a new one.");
      return;
    }
    try {
      finish(proven.get(), receiver, phone, now, inbound);
    } catch (RuntimeException failure) {
      log.warning("[manager-start] id=" + step.id() + " not finished cause="
          + failure.getClass().getSimpleName());
      delivery.fixed(receiver, phone, "Algo ha fallado. Escribe otra vez tu email y te enviamos otro código.\n"
          + "Something went wrong. Type your email again for a new code.");
    }
  }

  private void mail(Step step, String receiver, String phone, String email, Instant now) {
    String code = linking.newCode();
    if (!within(MAILS_PER_ADDRESS, "mail:" + email, now.plusSeconds(86400), now)
        || !starts.mailing(step.id(), email, ManagerLinkService.mailedHash(phone, code), now)) {
      delivery.fixed(receiver, phone, "Has pedido demasiados códigos. Prueba mañana desde la web.\n"
          + "Too many codes. Try again tomorrow from the website.");
      return;
    }
    try {
      linking.sendCode(email, phone, code);
    } catch (RuntimeException failure) {
      starts.mailFailed(step.id());
      log.warning("[manager-start] code mail failed cause=" + failure.getClass().getSimpleName());
      delivery.fixed(receiver, phone, "No hemos podido enviar el código. Revisa el email y escríbelo otra vez.\n"
          + "We could not send the code. Check the email and type it again.");
      return;
    }
    // In full: they typed it here, and a typo is what goes wrong most.
    delivery.fixed(receiver, phone, "Hemos enviado un código a " + email + ". Escríbelo aquí; caduca en 15"
        + " minutos. Si el email está mal, escríbelo de nuevo.\n\n"
        + "We sent a code to " + email + ". Type it here; it expires in 15 minutes. If the email is"
        + " wrong, type it again.");
  }

  /** The account exists, but this phone cannot be linked or written to now. */
  private void byHand(String phone, String receiver) {
    starts.end(phone);
    delivery.fixed(receiver, phone, "✅ Tu cuenta está creada, pero no hemos podido vincular este teléfono."
        + " Termina desde el panel con ese mismo email.\n"
        + "✅ Your account is ready, but we could not link this phone. Finish from the dashboard with that"
        + " same email.\n" + base + "/dashboard");
  }

  /** The address is proven. Everything from here can be asked for again with another code. */
  private void finish(String email, String receiver, String phone, Instant now, Instant inbound) {
    UserId user = accounts.ensureExists(Email.of(email)).id();
    if (!links.firstEligible(user)) {
      starts.end(phone);
      delivery.fixed(receiver, phone, "Ese email ya tiene una cuenta en marcha. Para usarla con este"
          + " teléfono, vincúlalo desde el panel.\n"
          + "That email already has a running account. To use it with this phone, link it from the"
          + " dashboard.\n" + base + "/dashboard/account");
      return;
    }
    if (!number.serves(user, bots)) {
      try {
        pool.assign(user, receiver);
      } catch (AssistantConflictException taken) {
        number.requestInvitation(user, bots);
      }
    }
    if (number.forAccount(user, bots).filter(l -> receiver.equals(l.phoneId())).isPresent()) {
      if (starts.link(user, receiver, phone, now, inbound)) linking.linked(user, receiver, phone);
      else byHand(phone, receiver);
      return;
    }
    // Somebody else took this number first. The account's own one writes when there is one.
    try {
      invites.optIn(user, phone, now, false);
    } catch (AssistantConflictException limit) {
      byHand(phone, receiver);
      return;
    }
    starts.end(phone);
    delivery.fixed(receiver, phone, "✅ Tu cuenta está creada. Estamos preparando tu número de administración:"
        + " te escribiremos desde él en cuanto esté listo. No tienes que hacer nada más.\n\n"
        + "✅ Your account is ready. We're preparing your admin number and will write to you from it as"
        + " soon as it's ready. You don't have to do anything else.");
  }
}
