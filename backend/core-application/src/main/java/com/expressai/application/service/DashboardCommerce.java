package com.expressai.application.service;

import static com.expressai.application.service.DashboardActions.require;

import com.expressai.application.port.in.CatalogProductsUseCase;
import com.expressai.application.port.in.CheckCatalogWabaConnectionUseCase;
import com.expressai.application.port.in.ConfigureBatchPreorderUseCase;
import com.expressai.application.port.in.DeleteBotCatalogUseCase;
import com.expressai.application.port.in.DeleteBotDocumentUseCase;
import com.expressai.application.port.in.GetBatchPreorderStatusUseCase;
import com.expressai.application.port.in.ManageBotSurveyUseCase;
import com.expressai.application.port.in.ManageDailyManualOrdersUseCase;
import com.expressai.application.port.in.UploadBotDocumentUseCase;
import com.expressai.application.port.in.UploadCatalogItemUseCase;
import com.expressai.application.port.out.DashboardLocks;
import com.expressai.application.port.out.DashboardLocks.Target;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.application.service.DashboardChanges.Change;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.DailyManualOrderId;
import com.expressai.domain.valuetype.SurveyQuestion;
import com.expressai.domain.valuetype.SurveySettings;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public record DashboardCommerce(
    DashboardReads reads, DashboardLocks locks, CheckCatalogWabaConnectionUseCase check,
    DeleteBotCatalogUseCase detach, UploadCatalogItemUseCase images, UploadBotDocumentUseCase upload,
    DeleteBotDocumentUseCase documents, ConfigureBatchPreorderUseCase preorders) {

  record Product(BotAssetId asset, String catalogId, CatalogProduct item) {}

  Product load(Bot b, DashboardActions action, Map<String, Object> args) {
    if (action != DashboardActions.UPDATE_PRODUCT && action != DashboardActions.DELETE_PRODUCT) return null;
    var catalog = catalog(b);
    var matches = reads.products().list(new CatalogProductsUseCase.Query(b.ownerId(), b.id())).stream()
        .filter(p -> p.retailerId().equals(args.get("retailer_id"))).toList();
    require(matches.size() == 1);
    return new Product(catalog.id(), catalog.catalogData().orElseThrow().metaCatalogId().value(), matches.getFirst());
  }

  BotAsset catalog(Bot b) {
    var asset = reads.catalog(b);
    require(locks.exclusiveCatalog(b.id(), asset.catalogData().orElseThrow().metaCatalogId().value()));
    return asset;
  }

  Change prepare(DashboardRequest r, Product product) {
    var b = r.bot();
    var user = b.ownerId();
    var id = b.id();
    return switch (r.action()) {
      case CREATE_PRODUCT, UPDATE_PRODUCT, DELETE_PRODUCT, CHECK_CATALOG, DELETE_CATALOG ->
          product(r, product);
      case UPLOAD_DOCUMENT -> {
        var f = r.file();
        require(f != null && !f.image());
        yield r.external(r.say("Añadir documento al conocimiento", "Add knowledge document",
            "Afegir document al coneixement") + r.attachment(), "",
            () -> upload.upload(new UploadBotDocumentUseCase.Command(user, id, f.bytes(), f.mime(), f.name())));
      }
      case DELETE_DOCUMENT -> {
        var target = BotAssetId.of(r.text("document_id"));
        var version = locks.version(id, Target.ASSET, target.value());
        var asset = reads.assets().findById(target).filter(a -> target.equals(a.id())
            && id.equals(a.botId()) && user.equals(a.ownerId()) && a.documentData().isPresent()).orElseThrow();
        yield r.external(r.say("Eliminar documento", "Delete document", "Eliminar document")
            + " · " + DashboardChanges.oneLine(asset.name()) + " [" + target + "]", version,
            () -> documents.delete(new DeleteBotDocumentUseCase.Command(user, id, target)));
      }
      case EDIT_NOTE, DELETE_NOTE -> {
        String target = r.text("entry_id");
        String version = locks.version(id, Target.NOTE, target);
        var note = reads.notes().list(user, id).stream().filter(n -> target.equals(n.id())
            && id.equals(n.botId())).findFirst().orElseThrow();
        String label = " [" + target + "] · " + DashboardChanges.oneLine(note.title()) + "\n" + DashboardChanges.oneLine(note.body());
        if (r.action() == DashboardActions.DELETE_NOTE) {
          yield new Change(r.say("Eliminar nota", "Delete note", "Eliminar nota") + label, version,
              () -> reads.notes().delete(user, id, target));
        }
        var edited = note.edited(r.text("title"), r.text("body"), reads.clock().now());
        yield new Change(r.say("Reemplazar nota", "Replace note", "Reemplaçar nota") + label
            + "\n→ " + edited.title() + "\n" + edited.body(), version,
            () -> reads.notes().update(user, id, target, edited.title(), edited.body()));
      }
      case ADD_ORDER -> {
        var date = reads.preorders().get(new GetBatchPreorderStatusUseCase.Command(user, id)).serviceDate();
        int n = r.number("rations");
        require(n > 0);
        yield new Change(r.say("Añadir pedido manual", "Add manual order", "Afegir comanda manual")
            + " · " + date + " · " + n + r.say(" raciones", " portions", " racions")
            + "\n" + r.text("note"), "", () -> {
              var order = reads.orders().add(new ManageDailyManualOrdersUseCase.AddCommand(
                  user, id, n, r.text("note")));
              require(id.equals(order.botId()) && date.equals(order.serviceDate()));
            });
      }
      case DELETE_ORDER -> {
        var target = DailyManualOrderId.of(r.text("order_id"));
        var version = locks.version(id, Target.ORDER, target.value());
        var order = reads.orders().listForCurrentDay(new ManageDailyManualOrdersUseCase.ListCommand(user, id))
            .stream().filter(o -> target.equals(o.id()) && id.equals(o.botId())).findFirst().orElseThrow();
        yield new Change(r.say("Eliminar pedido", "Delete order", "Eliminar comanda") + " [" + target + "] · "
            + order.serviceDate() + " · " + order.rations() + r.say(" raciones", " portions", " racions")
            + "\n" + DashboardChanges.oneLine(order.note().orElse("")), version, () -> reads.orders().delete(
                new ManageDailyManualOrdersUseCase.DeleteCommand(user, id, target)));
      }
      case BATCH_PREORDER -> {
        int minimum = r.number("minimum");
        require(minimum > 0);
        yield r.external(r.say("Reservas por lote", "Batch preorders", "Reserves per lot")
            + " · " + r.yes("enabled") + " · " + r.say("mínimo", "minimum", "mínim") + " " + minimum,
            "", () -> preorders.configure(new ConfigureBatchPreorderUseCase.Command(user, id,
                r.flag("enabled"), minimum)));
      }
      case CREATE_SURVEY, UPDATE_SURVEY, DELETE_SURVEY -> survey(r);
      default -> throw new IllegalArgumentException();
    };
  }

  private Change survey(DashboardRequest r) {
    Bot b = r.bot();
    require(b.hasCapability(Bot.CAPABILITY_SURVEYS));
    var user = b.ownerId();
    var id = b.id();
    boolean create = r.action() == DashboardActions.CREATE_SURVEY;
    String target = create ? "new" : r.text("survey_id");
    String label = "";
    if (!create) {
      var current = b.surveyById(target).orElseThrow();
      label = " [" + current.id() + "] · " + DashboardChanges.oneLine(current.name());
      if (r.action() == DashboardActions.DELETE_SURVEY) {
        return r.external(r.say("Eliminar encuesta", "Delete survey", "Eliminar enquesta") + label,
            current.toString(), () -> reads.surveys().delete(
                new ManageBotSurveyUseCase.SurveyCommand(user, id, target, null)));
      }
    }
    require(b.whatsappBusinessAccountId().isPresent());
    var questions = r.list("questions").stream()
        .map(q -> new SurveyQuestion(q, SurveyQuestion.Type.TEXT, true, List.of())).toList();
    require(!questions.isEmpty());
    var settings = new SurveySettings(target, r.text("title"), r.flag("enabled"), r.text("trigger"),
        r.text("button"), r.text("header"), r.text("body"), null, null, questions);
    String summary = (create ? r.say("Crear encuesta", "Create survey", "Crear enquesta")
        : r.say("Reemplazar encuesta", "Replace survey", "Reemplaçar enquesta")) + label
        + "\n" + settings.name() + " · " + settings.triggerCommand() + " · "
        + r.say("Activa", "Enabled", "Activa") + " = " + r.yes("enabled")
        + "\n" + r.text("header") + "\n" + settings.bodyText() + "\n[" + settings.ctaText() + "]\n"
        + r.say("Texto obligatorio", "Required text", "Text obligatori") + "\n"
        + String.join("\n", r.list("questions"));
    return r.external(summary, b.surveys().toString(), () -> {
      if (create) reads.surveys().create(new ManageBotSurveyUseCase.Command(user, id, settings));
      else reads.surveys().update(new ManageBotSurveyUseCase.SurveyCommand(user, id, target, settings));
    });
  }

  private Change product(DashboardRequest r, Product product) {
    var b = r.bot();
    var user = b.ownerId();
    var id = b.id();
    var asset = catalog(b);
    String catalogId = asset.catalogData().orElseThrow().metaCatalogId().value();
    String version = DashboardTools.hash(locks.version(id, Target.ASSET, asset.id().value()), asset.id(), catalogId);
    String target = " · " + DashboardChanges.oneLine(asset.name()) + " [" + asset.id() + "]";
    if (r.action() == DashboardActions.CHECK_CATALOG) {
      return r.external(r.say("Comprobar conexión", "Check connection", "Comprovar connexió") + target,
          version, () -> check.check(new CheckCatalogWabaConnectionUseCase.Command(user, id)));
    }
    if (r.action() == DashboardActions.DELETE_CATALOG) {
      return r.external(r.say("Desvincular catálogo y eliminar fotos", "Detach catalog and delete photos",
          "Desvincular catàleg i eliminar fotos") + target, version,
          () -> detach.delete(new DeleteBotCatalogUseCase.Command(user, id)));
    }
    boolean create = r.action() == DashboardActions.CREATE_PRODUCT;
    if (!create) {
      require(product.asset().equals(asset.id()) && product.catalogId().equals(catalogId));
      var item = product.item();
      version = DashboardTools.hash(version, item);
      target += "\n" + DashboardChanges.oneLine(item.name()) + " [" + item.retailerId() + "] · "
          + item.amountMinor() + " " + item.currency() + r.say(" (unidades menores)", " (minor units)", " (unitats menors)");
      if (r.action() == DashboardActions.DELETE_PRODUCT) {
        return r.external(r.say("Eliminar producto", "Delete product", "Eliminar producte") + target, version,
            () -> reads.products().delete(new CatalogProductsUseCase.DeleteCommand(user, id, item.retailerId())));
      }
    }
    require(!create || r.file() != null);
    require(r.file() == null || r.file().image());
    long price = Long.parseLong(r.text("amount_minor"));
    String currency = r.text("currency").toUpperCase(Locale.ROOT);
    String stock = r.text("inventory");
    Integer inventory = stock.equals(create ? "unlimited" : "keep") ? null : Integer.valueOf(stock);
    require(price >= 0 && currency.matches("[A-Z]{3}") && (inventory == null || inventory >= 0)
        && (inventory == null || inventory != 0 || !r.flag("available")) && r.text("category").length() <= 24);
    String summary = (create ? r.say("Crear producto", "Create product", "Crear producte")
        : r.say("Modificar producto", "Update product", "Modificar producte")) + target + "\n"
        + r.text("title") + " · " + r.text("category") + "\n" + r.text("description")
        + "\n" + price + " " + currency + r.say(" (unidades menores)", " (minor units)", " (unitats menors)")
        + " · " + r.say("Disponible", "Available", "Disponible") + " = " + r.yes("available")
        + " · Stock = " + (inventory != null ? stock : create ? "∞" : r.say("igual", "unchanged", "igual"))
        + r.attachment();
    return r.external(summary, version, () -> {
      String url = null;
      var f = r.file();
      if (f != null) {
        var saved = images.upload(new UploadCatalogItemUseCase.Command(user, asset.id(), f.bytes(), f.mime(), f.name()));
        require(user.equals(saved.ownerId()) && asset.id().equals(saved.botAssetId()));
        url = saved.publicUrl();
      }
      if (create) {
        reads.products().create(new CatalogProductsUseCase.CreateCommand(user, id, r.text("title"),
            r.text("description"), price, currency, r.flag("available"), inventory, r.text("category"), url));
      } else {
        reads.products().update(new CatalogProductsUseCase.UpdateCommand(user, id, r.text("retailer_id"),
            r.text("title"), r.text("description"), price, currency, r.flag("available"), inventory,
            r.text("category"), url));
      }
    });
  }
}
