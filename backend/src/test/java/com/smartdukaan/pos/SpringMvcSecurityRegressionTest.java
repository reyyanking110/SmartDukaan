package com.smartdukaan.pos;

import static org.assertj.core.api.Assertions.*;

import java.util.List;
import java.util.Map;
import javax.xml.transform.Source;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContextException;
import org.springframework.core.MethodParameter;
import org.springframework.core.ReactiveAdapterRegistry;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.accept.ContentNegotiationManager;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.async.StandardServletAsyncWebRequest;
import org.springframework.web.context.request.async.WebAsyncUtils;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.ViewResolver;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitterReturnValueHandler;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.view.xslt.XsltView;

/** Exercise vulnerable framework paths without enabling either feature in the POS. */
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

  static class FragmentController {
    SseEmitter fragment() { return null; }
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
    var request = new MockHttpServletRequest();
    var response = new MockHttpServletResponse();
    var webRequest = new ServletWebRequest(request, response);
    request.setAsyncSupported(true);
    WebAsyncUtils.getAsyncManager(webRequest)
      .setAsyncWebRequest(new StandardServletAsyncWebRequest(request, response));
    // Mirror the explicit resolver/converter setup of Spring's upstream regression.
    var handler = new ResponseBodyEmitterReturnValueHandler(
      List.of(new StringHttpMessageConverter()), ReactiveAdapterRegistry.getSharedInstance(),
      new SyncTaskExecutor(), new ContentNegotiationManager(),
      List.of((ViewResolver) (name, locale) -> view), null);
    var emitter = new SseEmitter();
    var returnType = new MethodParameter(FragmentController.class.getDeclaredMethod("fragment"), -1);
    handler.handleReturnValue(emitter, returnType, new ModelAndViewContainer(), webRequest);
    emitter.send(SseEmitter.event().data(new ModelAndView("fragment", Map.of(
      "payload", "normal\nevent: injected\ndata: attacker\n\nlast"))));
    emitter.complete();
    assertThat(response.getStatus()).isEqualTo(200);
    assertThat(response.getContentType()).startsWith("text/event-stream");
    String body = response.getContentAsString();
    assertThat(body).contains("normal", "last</p>")
      .doesNotContain("\nevent: injected", "\ndata: attacker", "\n\nlast");
    assertThat(body.lines().filter(line -> line.contains("injected") || line.contains("attacker") || line.contains("last")))
      .isNotEmpty().allMatch(line -> line.startsWith("data:"));
  }
}
