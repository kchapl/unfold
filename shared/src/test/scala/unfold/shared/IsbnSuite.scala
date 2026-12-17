package unfold.shared

import munit.FunSuite

class IsbnSuite extends FunSuite {
  test("isbn13 validation") {
    assert(Isbn.isValidIsbn13("9780306406157"))
    assert(!Isbn.isValidIsbn13("9780306406158"))
    assert(!Isbn.isValidIsbn13("123"))
  }

  test("parse publication year") {
    assertEquals(Isbn.parsePublicationYear(Some("2001")), Some(2001))
    assertEquals(Isbn.parsePublicationYear(Some("July 2019")), Some(2019))
    assertEquals(Isbn.parsePublicationYear(None), None)
  }

  test("lookup upgrades isbn10 to isbn13")(
    assertEquals(Isbn.isbn10ToIsbn13("0143127741"), Some("9780143127741"))
  )
}
