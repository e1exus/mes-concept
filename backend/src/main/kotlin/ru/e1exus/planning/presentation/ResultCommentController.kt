package ru.e1exus.planning.presentation

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import ru.e1exus.access.asAccount
import ru.e1exus.access.currentAccount
import ru.e1exus.access.requireEmployee
import ru.e1exus.planning.application.ResultComments

data class CommentRequest(val content: String)

@RestController
class ResultCommentController(private val comments: ResultComments) {
  @GetMapping("/api/executions/{id}/result/comments")
  fun list(@PathVariable id: Long) = comments.list(id)

  @PostMapping("/api/executions/{id}/result/comments")
  fun create(@PathVariable id: Long, @RequestBody request: CommentRequest) = currentAccount().let {
    comments.create(id, it.requireEmployee(), request.content).asAccount(it)
  }
}
