package com.asktheclass.shared.internal;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Serves the floating panel (static files in {@code static/panel/}, ADR 0008) at
 * {@code /panel/}. The trailing slash matters: the page loads its files by relative path.
 */
@Configuration(proxyBeanMethods = false)
class PanelConfiguration implements WebMvcConfigurer {

	@Override
	public void addViewControllers(ViewControllerRegistry registry) {
		registry.addRedirectViewController("/panel", "/panel/");
		registry.addViewController("/panel/").setViewName("forward:/panel/index.html");
	}

}
