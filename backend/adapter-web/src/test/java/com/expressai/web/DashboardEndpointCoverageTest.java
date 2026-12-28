package com.expressai.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.policy.OwnerActionPolicy;
import com.expressai.application.service.DashboardActions;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

class DashboardEndpointCoverageTest {
  @Test
  void everyMappedMethodAndRouteHasAnExplicitDecision() throws Exception {
    var expected = new ArrayList<String>();
    var actions = new HashSet<String>();
    for (String line : Files.readAllLines(Path.of(
        getClass().getResource("/dashboard-endpoints.txt").toURI()))) {
      String[] parts = line.split(" ", 5);
      expected.add(parts[0] + " " + parts[1] + " " + parts[2]);
      String value = parts[4];
      switch (parts[3]) {
        case "ACTION" -> actions.addAll(List.of(value.split(",")));
        case "LINK" -> assertThat(DashboardActions.LINKS).contains(value);
        case "TOOL" -> assertThat(OwnerActionPolicy.level(value)).isPresent();
        case "EXCLUDED" -> assertThat(value).isNotBlank();
        case "PART_B" -> assertThat(value).isIn("3.3", "3.4", "3.5", "3.6", "4.1");
        default -> throw new AssertionError(line);
      }
    }
    assertThat(actions).containsExactlyInAnyOrderElementsOf(DashboardActions.names());
    var scan = new ClassPathScanningCandidateComponentProvider(false);
    scan.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
    var routes = new Routes();
    for (var bean : scan.findCandidateComponents("com.expressai")) {
      routes.inspect(Class.forName(bean.getBeanClassName()));
    }
    assertThat(routes.found).containsExactlyInAnyOrderElementsOf(expected);
  }

  private static final class Routes extends RequestMappingHandlerMapping {
    final List<String> found = new ArrayList<>();

    void inspect(Class<?> type) {
      org.springframework.util.ReflectionUtils.doWithMethods(type, method -> {
        var info = getMappingForMethod(method, type);
        if (info == null) return;
        var verbs = info.getMethodsCondition().getMethods();
        assertThat(verbs).as(method.toString()).isNotEmpty();
        for (var verb : verbs) {
          for (var path : info.getPatternValues()) {
            found.add(type.getSimpleName() + "." + method.getName() + " " + verb + " " + path);
          }
        }
      }, org.springframework.util.ReflectionUtils.USER_DECLARED_METHODS);
    }
  }
}
