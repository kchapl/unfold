package unfold.shared

import munit.FunSuite

class CategorySuite extends FunSuite {
  test("normalise major bisac rejects non categories") {
    val reject: List[Option[String]] = List(
      Some("823.92"),
      Some("823/.914"),
      Some("623.45119"),
      Some("en"),
      Some("EN"),
      Some("eng"),
      Some("book"),
      Some("books"),
      Some("ebook"),
      Some("e-book"),
      Some("print"),
      Some("audio"),
      Some("paperback"),
      Some("hardcover"),
      Some("416"),
      Some("123"),
      Some("Unknown"),
      Some(""),
      None
    )
    reject.foreach(value => assertEquals(Category.normaliseMajorBisac(value), None, value.toString))
  }

  test("normalise major bisac canonicalises known categories") {
    assertEquals(Category.normaliseMajorBisac(Some("fiction")), Some("FICTION"))
    assertEquals(Category.normaliseMajorBisac(Some("Fiction")), Some("FICTION"))
    assertEquals(Category.normaliseMajorBisac(Some("HISTORY")), Some("HISTORY"))
    assertEquals(Category.normaliseMajorBisac(Some("Biography")), Some("BIOGRAPHY & AUTOBIOGRAPHY"))
    assertEquals(Category.normaliseMajorBisac(Some("Political Science")), Some("POLITICAL SCIENCE"))
    assertEquals(Category.normaliseMajorBisac(Some("art")), Some("ART"))
    assertEquals(Category.normaliseMajorBisac(Some("poetry")), Some("POETRY"))
    assertEquals(Category.normaliseMajorBisac(Some("drama")), Some("DRAMA"))
    assertEquals(Category.normaliseMajorBisac(Some("random valid category")), Some("RANDOM VALID CATEGORY"))
  }

  test("normalise bisac category filters invalid subcategories") {
    assertEquals(
      Category.normaliseBisacCategory(Some("FICTION / Literary")),
      (Some("FICTION / Literary"), Some("FICTION"), Some("Literary"))
    )
    assertEquals(
      Category.normaliseBisacCategory(Some("History / Europe")),
      (Some("HISTORY / Europe"), Some("HISTORY"), Some("Europe"))
    )
    assertEquals(
      Category.normaliseBisacCategory(Some("FICTION / 416")),
      (Some("FICTION"), Some("FICTION"), None)
    )
    assertEquals(
      Category.normaliseBisacCategory(Some("HISTORY / en")),
      (Some("HISTORY"), Some("HISTORY"), None)
    )
    assertEquals(Category.normaliseBisacCategory(Some("823.92 / Literary")), (None, None, None))
    assertEquals(Category.normaliseBisacCategory(Some("en")), (None, None, None))
  }

  test("category label for a book prefers major and falls back") {
    assertEquals(Category.categoryLabelForBook(Book(bisacMainCategory = Some("FICTION"))), "Fiction")
    assertEquals(Category.categoryLabelForBook(Book(bisacCategory = Some("HISTORY / Europe"))), "History")
    assertEquals(Category.categoryLabelForBook(Book(bisacCategory = Some("823.914"))), Category.Unknown)
    assertEquals(Category.categoryLabelForBook(Book()), Category.Unknown)
  }

  test("is dewey category") {
    val cases = List(
      (Some("823.914"), true),
      (Some("823"), true),
      (Some(" 823.914 "), true),
      (Some("FICTION / General"), false),
      (Some("FICTION"), false),
      (Some("en"), false),
      (Some("416"), true),
      (Some("..."), false),
      (Some("   "), false),
      (Some(""), false),
      (None, false)
    )
    cases.foreach { case (value, expected) =>
      assertEquals(Category.isDeweyCategory(value), expected, value.toString)
    }
  }

  test("a real category replaces whatever is stored") {
    val stored   = Category(Some("823.914"), Some("823.914"), None)
    val incoming = Category(Some("FICTION / General"), Some("FICTION"), Some("General"))
    assertEquals(Category.resolveCategory(incoming, stored), incoming)
  }

  test("a dewey code does not replace a real category") {
    val stored   = Category(Some("FICTION / General"), Some("FICTION"), Some("General"))
    val incoming = Category(Some("823.914"), Some("823.914"), None)
    assertEquals(Category.resolveCategory(incoming, stored), stored)
  }

  test("a dewey code does not replace another dewey code") {
    val stored   = Category(Some("823.914"), Some("823.914"), None)
    val incoming = Category(Some("999.9"), Some("999.9"), None)
    assertEquals(Category.resolveCategory(incoming, stored), stored)
  }

  test("a dewey code fills the gap when nothing is stored") {
    val incoming = Category(Some("823.914"), Some("823.914"), None)
    assertEquals(Category.resolveCategory(incoming, Category()), incoming)
  }

  test("an absent category leaves the stored one standing") {
    val stored = Category(Some("FICTION / General"), Some("FICTION"), Some("General"))
    assertEquals(Category.resolveCategory(Category(), stored), stored)
    assertEquals(Category.resolveCategory(Category(None, None, None), stored), stored)
  }

  test("a whitespace only category counts as absent") {
    val stored = Category(Some("FICTION"), Some("FICTION"), None)
    assertEquals(Category.resolveCategory(Category(Some("   ")), stored), stored)
  }

  test("the pair is derived when only the category is given") {
    val stored   = Category(Some("HISTORY / Ancient / General"), Some("HISTORY"), Some("Ancient / General"))
    val incoming = Category(Some("FICTION / Literary"))
    assertEquals(
      Category.resolveCategory(incoming, stored),
      Category(Some("FICTION / Literary"), Some("FICTION"), Some("Literary"))
    )
  }

  test("the winning value is never rewritten by the derivation") {
    val incoming = Category(Some("History / Europe"))
    assertEquals(Category.resolveCategory(incoming, Category()).category, Some("History / Europe"))
  }

  test("every subject is normalised and duplicates collapse by label") {
    val subjects = Category.normaliseSubjects(
      List("Fiction / Mystery", "Murder", "FICTION / Mystery", "823.914", "en", "BOOK")
    )
    assertEquals(subjects.map(_.main), List(Some("FICTION"), Some("MURDER")))
    assertEquals(
      subjects.head,
      Subject(Some("FICTION / Mystery"), Some("FICTION"), Some("Mystery"))
    )
  }

  test("a legacy row reads as one subject and nothing reads as none") {
    assertEquals(
      Category.subjectsForBook(Book(bisacCategory = Some("HISTORY / Europe"))),
      List(Subject(Some("HISTORY / Europe"), Some("HISTORY"), Some("Europe")))
    )
    assertEquals(
      Category.subjectsForBook(Book(bisacCategory = Some("en"), bisacMainCategory = Some("FICTION"))),
      List(Subject(Some("FICTION"), Some("FICTION"), None))
    )
    assertEquals(Category.subjectsForBook(Book()), Nil)
  }

  test("a category that arrives without a list joins the merge") {
    val stored                = Book(subjects = List(Subject(Some("FICTION"), Some("FICTION"), None)))
    val (subjectList, legacy) = Category.resolveSubjects(
      stored,
      Nil,
      Category(Some("HISTORY"), Some("HISTORY"), None),
      merge = true
    )
    assertEquals(subjectList.map(_.main), List(Some("FICTION"), Some("HISTORY")))
    assertEquals(legacy.category, Some("FICTION"))
  }

  test("an edit that changes only the sub category replaces the list") {
    val stored = Book(subjects = List(Subject(Some("FICTION / Mystery"), Some("FICTION"), Some("Mystery"))))
    val (subjectList, legacy) = Category.resolveSubjects(
      stored,
      Nil,
      Category(Some("FICTION / Fantasy"), Some("FICTION"), Some("Fantasy")),
      categoryIsAuthoritative = true
    )
    assertEquals(subjectList, List(Subject(Some("FICTION / Fantasy"), Some("FICTION"), Some("Fantasy"))))
    assertEquals(legacy.category, Some("FICTION / Fantasy"))
  }

  test("a stored subject list wins over the legacy pair") {
    val book = Book(
      bisacCategory = Some("Fiction"),
      subjects = List(
        Subject(Some("FICTION / Mystery"), Some("FICTION"), Some("Mystery")),
        Subject(Some("MURDER"), Some("MURDER"), None)
      )
    )
    assertEquals(Category.categoryLabelsForBook(book), List("Fiction", "Murder"))
  }

  test("publisher slug strips suffixes and keeps the frozen shape")(
    assertEquals(Publisher.slug("Harper & Row"), "harper-&-row")
  )
}
