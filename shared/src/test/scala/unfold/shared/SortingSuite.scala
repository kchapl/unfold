package unfold.shared

import munit.FunSuite

class SortingSuite extends FunSuite {
  test("a title sort orders by subtitle when the main titles match") {
    val books = List(
      Book(title = "The Expanse", subtitle = Some("Leviathan Wakes")),
      Book(title = "The Expanse", subtitle = Some("Abaddon's Gate"))
    )
    val ordered = Sorting.sortBooks(books, sortBy = "title")
    assertEquals(ordered.map(_.subtitle), List(Some("Abaddon's Gate"), Some("Leviathan Wakes")))
  }

  test("an author sort prefers a stored family name and falls back for the rest") {
    val books = List(
      Book(id = 1, title = "Beethoven", authors = List("Ludwig van Beethoven")),
      Book(id = 2, title = "King", authors = List("Stephen King"))
    )
    val parts = Map(
      1 -> List(AuthorParts(Some("Ludwig"), Some("van Beethoven"))),
      2 -> List(AuthorParts(None, None))
    )
    val ordered = Sorting.sortByAuthor(books, authorParts = parts)
    assertEquals(ordered.map(_.title), List("King", "Beethoven"))
  }
}
