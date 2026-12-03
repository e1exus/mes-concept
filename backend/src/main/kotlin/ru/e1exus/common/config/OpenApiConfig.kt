package ru.e1exus.common.config

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class OpenApiConfig {

  @Bean
  fun openAPI(): OpenAPI {
    return OpenAPI().info(
      Info()
        .title("Управление производством лодок")
        .description("API для управления заказами, работами, доступностью сотрудников и планированием производства.")
        .version("1.0")
    )
  }
}