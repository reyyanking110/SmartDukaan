package com.smartdukaan.pos;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.Map;
import javax.xml.transform.Source;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContextException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.view.xslt.XsltView;

/** Exercise the vulnerable framework paths without adding either feature to the POS. */
class SpringMvcSecurityRegressionTest {
  static class ExposedXsltView extends XsltView {
    Source stylesheet() { return getStylesheetSource(); }
  }

  @Test
  void cve47884RejectsTraversalBeforeResourceLookup() {
    for (String path : new String[] { "../private.xsl", "templates/../../private.xsl", "/WEB-INF/private.xsl" }) {
      var view = new ExposedXsltView();
      view.setUrl(path);
      assertThatThrownBy(view::stylesheet)
        .isInstanceOf(ApplicationContextException.class)
        .hasMessageContaining("Invalid XSLT stylesheet location");
    }
  }

  @RestController
  static class FragmentController {
    @GetMapping(value = "/fragment", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter fragment() throws Exception {
      var emitter = new SseEmitter();
      emitter.send(SseEmitter.event().data(new ModelAndView("fragment", Map.of(
        "payload", "normal\nevent: injected\ndata: attacker\n\nlast"))));
      emitter.complete();
      return emitter;
    }
  }

  @Test
  void cve47890PrefixesEveryLineOfRenderedSseFragment() throws Exception {
    View view = new View() {
      public String getContentType() { return "text/html"; }
      public void render(Map<String, ?> model, jakarta.servlet.http.HttpServletRequest request,
          jakarta.servlet.http.HttpServletResponse response) throws Exception {
        response.getWriter().write("<p>" + model.get("payload") + "</p>");
      }
    };
    var mvc = MockMvcBuilders.standaloneSetup(new FragmentController())
      .setViewResolvers((name, locale) -> view).build();
    var result = mvc.perform(get("/fragment")).andReturn();
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    assertThat(result.getResponse().getContentType()).startsWith("text/event-stream");
    String body = result.getResponse().getContentAsString();
    assertThat(body).contains("normal", "last</p>")
      .doesNotContain("\nevent: injected", "\ndata: attacker", "\n\nlast");
    assertThat(body.lines().filter(line -> line.contains("injected") || line.contains("attacker") || line.contains("last")))
      .allMatch(line -> line.startsWith("data:"));
  }
}
