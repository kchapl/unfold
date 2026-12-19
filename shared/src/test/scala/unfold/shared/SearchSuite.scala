package unfold.shared

import munit.FunSuite

class SearchSuite extends FunSuite {
  private def titles(hits: List[SearchHit]): List[String] = hits.map(_.book.title)

  test("search books by title") {
    val books = List(
      Book(id = 1, isbn13 = "1", title = "The Great Gatsby", author = "Fitzgerald", authors = List("Fitzgerald")),
      Book(id = 2, isbn13 = "2", title = "To Kill a Mockingbird", author = "Lee", authors = List("Lee"))
    )
    val results = Search.searchBooks(books, Nil, "gatsby")
    assertEquals(results.length, 1)
    assertEquals(results.head.book.title, "The Great Gatsby")
  }

  test("search books by subtitle") {
    val books = List(
      Book(
        id = 1,
        isbn13 = "9780241181346",
        title = "The Spy and the Traitor",
        subtitle = Some("The Greatest Espionage Story of the Cold War"),
        author = "Ben Macintyre",
        authors = List("Ben Macintyre")
      )
    )
    val results = Search.searchBooks(books, Nil, "espionage")
    assertEquals(results.length, 1)
    assertEquals(results.head.book.subtitle, Some("The Greatest Espionage Story of the Cold War"))
  }

  test("a stored title still answers to the name it was split from") {
    val books = List(
      Book(
        id = 1,
        isbn13 = "9781635575637",
        title = "Piranesi",
        subtitle = Some("A Novel"),
        author = "Susanna Clarke",
        authors = List("Susanna Clarke")
      )
    )
    List("Piranesi: A Novel", "Piranesi - A Novel").foreach(written =>
      assertEquals(titles(Search.searchBooks(books, Nil, written)), List("Piranesi"), written)
    )
  }

  test("search books by author") {
    val books = List(
      Book(
        id = 1,
        isbn13 = "1",
        title = "Gatsby",
        author = "F. Scott Fitzgerald",
        authors = List("F. Scott Fitzgerald")
      ),
      Book(id = 2, isbn13 = "2", title = "Mockingbird", author = "Harper Lee", authors = List("Harper Lee"))
    )
    val results = Search.searchBooks(books, Nil, "harper")
    assertEquals(results.length, 1)
    assertEquals(results.head.book.author, "Harper Lee")
  }

  test("search books by isbn") {
    val books = List(
      Book(id = 1, isbn13 = "9780000000001", title = "Gatsby", author = "A", authors = List("A"))
    )
    val results = Search.searchBooks(books, Nil, "9780000000001")
    assertEquals(results.length, 1)
    assertEquals(results.head.book.isbn13, "9780000000001")
  }

  test("search special characters treated literally") {
    val books = List(
      Book(id = 1, isbn13 = "1", title = "The Great. Gatsby", author = "A", authors = List("A")),
      Book(
        id = 2,
        isbn13 = "2",
        title = "Catcher in the Rye",
        author = "J.D. Salinger",
        authors = List("J.D. Salinger")
      )
    )
    assertEquals(Search.searchBooks(books, Nil, ".").length, 2)
  }

  test("regex ignored") {
    val book = Book(id = 1, title = "The Hitchhiker's Guide")
    assertEquals(Search.calculateRelevanceScore(book, Nil, "Hitch.*Guide"), 0.0)
    assertEquals(Search.calculateRelevanceScore(book, Nil, "^The"), 0.0)
  }

  test("search books by reading status") {
    val books   = List(Book(id = 1, title = "Gatsby", author = "A", authors = List("A")))
    val records = List(Reading(id = 1, bookId = 1, status = "Completed"))
    val results = Search.searchBooks(books, records, "completed")
    assertEquals(results.length, 1)
    assertEquals(results.head.book.title, "Gatsby")
  }

  test("search relevance scoring") {
    val books = List(
      Book(id = 1, title = "Python Programming", description = Some("A book")),
      Book(id = 2, title = "Learn Code", description = Some("Python mentioned here"))
    )
    val results = Search.searchBooks(books, Nil, "python")
    assertEquals(results.length, 2)
    assertEquals(results.head.book.title, "Python Programming")
  }

  test("search empty query") {
    val books = List(Book(id = 1, title = "Gatsby"))
    assertEquals(Search.searchBooks(books, Nil, "").length, 0)
    assertEquals(Search.searchBooks(books, Nil, "   ").length, 0)
  }

  test("calculate relevance score exact match bonus") {
    val book1 = Book(id = 1, title = "Python")
    val book2 = Book(id = 2, title = "Python Programming")
    assert(Search.calculateRelevanceScore(book1, Nil, "python") > Search.calculateRelevanceScore(book2, Nil, "python"))
  }

  test("search with series") {
    val books   = List(Book(id = 1, title = "HP 1", series = Some("Harry Potter")))
    val results = Search.searchBooks(books, Nil, "harry potter")
    assertEquals(results.length, 1)
    assertEquals(results.head.book.series, Some("Harry Potter"))
  }

  test("search ignores case") {
    val book = Book(id = 1, title = "Project Hail Mary", author = "Andy Weir", authors = List("Andy Weir"))
    assertEquals(titles(Search.searchBooks(List(book), Nil, "HAIL MARY")), List("Project Hail Mary"))
    assertEquals(
      Search.calculateRelevanceScore(book, Nil, "HAIL MARY"),
      Search.calculateRelevanceScore(book, Nil, "hail mary")
    )
  }

  test("search tolerates a typo in a title") {
    val book = Book(id = 1, title = "Project Hail Mary", author = "Andy Weir", authors = List("Andy Weir"))
    assertEquals(titles(Search.searchBooks(List(book), Nil, "hail mairy")), List("Project Hail Mary"))
  }

  test("search tolerates a transposed letter in an author name") {
    val book = Book(id = 1, title = "Project Hail Mary", author = "Andy Weir", authors = List("Andy Weir"))
    assertEquals(titles(Search.searchBooks(List(book), Nil, "andy wier")), List("Project Hail Mary"))
  }

  test("search tolerates a typo and matches the rest of a word") {
    val book = Book(id = 1, title = "Project Hail Mary", author = "Andy Weir", authors = List("Andy Weir"))
    assertEquals(titles(Search.searchBooks(List(book), Nil, "projet hail mar")), List("Project Hail Mary"))
  }

  test("an exact word outranks a corrected one") {
    val books   = List(Book(id = 1, title = "Mery"), Book(id = 2, title = "Mary"))
    val results = Search.searchBooks(books, Nil, "mary")
    assertEquals(titles(results), List("Mary", "Mery"))
    assert(
      Search.calculateRelevanceScore(books(1), Nil, "mary") > Search.calculateRelevanceScore(books(0), Nil, "mary")
    )
  }

  test("short words are not corrected") {
    val book = Book(id = 1, title = "Dune", author = "Frank Herbert", authors = List("Frank Herbert"))
    assertEquals(Search.calculateRelevanceScore(book, Nil, "dan"), 0.0)
  }

  test("search returns nothing when no word is close") {
    val books = List(Book(id = 1, title = "Dune", author = "Frank Herbert", authors = List("Frank Herbert")))
    assertEquals(Search.searchBooks(books, Nil, "zzzz"), Nil)
  }

  test("every query word has to match somewhere") {
    val books = List(Book(id = 1, title = "Hail Caesar", author = "A", authors = List("A")))
    assertEquals(Search.searchBooks(books, Nil, "hail mary"), Nil)
  }

  test("query words may land in different fields") {
    val book = Book(id = 1, title = "Project Hail Mary", author = "Andy Weir", authors = List("Andy Weir"))
    assertEquals(titles(Search.searchBooks(List(book), Nil, "hail weir")), List("Project Hail Mary"))
  }
}
