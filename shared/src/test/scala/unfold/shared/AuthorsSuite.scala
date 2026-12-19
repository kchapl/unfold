package unfold.shared

import munit.FunSuite

class AuthorsSuite extends FunSuite {
  test("parse reads a semicolon list")(
    assertEquals(Authors.parse("Neil Gaiman; Terry Pratchett"), List("Neil Gaiman", "Terry Pratchett"))
  )

  test("parse reads and and ampersand lists") {
    assertEquals(Authors.parse("Neil Gaiman and Terry Pratchett"), List("Neil Gaiman", "Terry Pratchett"))
    assertEquals(Authors.parse("Neil Gaiman & Terry Pratchett"), List("Neil Gaiman", "Terry Pratchett"))
  }

  test("parse reads a single comma as last first")(
    assertEquals(Authors.parse("Austen, Jane"), List("Austen, Jane"))
  )

  test("parse reads two commas as a list")(
    assertEquals(Authors.parse("Gaiman, Pratchett, Adams"), List("Gaiman", "Pratchett", "Adams"))
  )

  test("parse ignores blank parts") {
    assertEquals(Authors.parse(" Gaiman ; ; Pratchett ; "), List("Gaiman", "Pratchett"))
    assertEquals(Authors.parse(""), Nil)
    assertEquals(Authors.parse("   "), Nil)
  }

  test("display joins what a reader reads") {
    assertEquals(Authors.display(List("Neil Gaiman", "Terry Pratchett")), "Neil Gaiman, Terry Pratchett")
    assertEquals(Authors.display(List(" Jane Austen ", "")), "Jane Austen")
    assertEquals(Authors.display(Nil), "")
  }

  test("identity folds case and whitespace but not spelling") {
    assertEquals(Authors.identity("Tristan Gooley"), Authors.identity("tristan gooley"))
    assertEquals(Authors.identity("Tristan Gooley"), Authors.identity("  Tristan   Gooley "))
    assert(Authors.identity("Sara") != Authors.identity("Sarah"))
    assertEquals(Authors.identity("Robert HUTCHINSON"), Authors.identity("Robert Hutchinson"))
  }

  test("one author per name keeps the first spelling") {
    assertEquals(Authors.oneAuthorPerName(List("Graham Swift", "Graham Swift")), List("Graham Swift"))
    assertEquals(Authors.oneAuthorPerName(List("Tristan gooley", "Tristan Gooley")), List("Tristan gooley"))
    assertEquals(
      Authors.oneAuthorPerName(List("Neil Gaiman", "Terry Pratchett")),
      List("Neil Gaiman", "Terry Pratchett")
    )
    assertEquals(Authors.oneAuthorPerName(List("", "  ")), Nil)
  }

  test("slug keeps its shape") {
    assertEquals(Authors.slug("Jane Austen"), "jane-austen")
    assertEquals(Authors.slug("J.R.R. Tolkien"), "jrr-tolkien")
    assertEquals(Authors.slug("Austen, Jane"), "austen,-jane")
    assertEquals(Authors.slug("Saint-Exup\u00e9ry"), "saint-exup\u00e9ry")
    assertEquals(Authors.slug("Tristan  Gooley"), "tristan-gooley")
    assertEquals(Authors.slug("Tristan Gooley"), "tristan-gooley")
    assertEquals(Authors.slug(""), "")
  }

  test("matches compares the page slug") {
    assert(Authors.matches("Jane Austen", "jane-austen"))
    assert(Authors.matches("Jane Austen", "JANE-AUSTEN"))
    assert(!Authors.matches("Jane Austen", "neil-gaiman"))
    assert(!Authors.matches("Jane Austen", ""))
    assert(Authors.matches("Tristan Gooley", "tristan--gooley"))
    assert(Authors.matches("Jean - Paul Sartre", "jean---paul-sartre"))
  }

  test("name parts reads only the splits a name states") {
    assertEquals(Authors.nameParts("Jane Austen"), Some(("Jane", "Austen")))
    assertEquals(Authors.nameParts("Austen, Jane"), Some(("Jane", "Austen")))
    assertEquals(Authors.nameParts("J.R.R. Tolkien"), Some(("J.R.R.", "Tolkien")))
    assertEquals(Authors.nameParts("Homer"), None)
    assertEquals(Authors.nameParts("Neil Gaiman & Terry Pratchett"), None)
    assertEquals(Authors.nameParts("Editors (ed.)"), None)
    assertEquals(Authors.nameParts("A, B, C"), None)
    assertEquals(Authors.nameParts("Graham Swift, Graham Swift"), None)
    assertEquals(Authors.nameParts(""), None)
  }

  test("parts match a split of the same words") {
    assert(Authors.partsMatch("Ludwig van Beethoven", "Ludwig", "van Beethoven"))
    assert(Authors.partsMatch("Ludwig van Beethoven", "Ludwig van", "Beethoven"))
    assert(Authors.partsMatch("Austen, Jane", "Jane", "Austen"))
    assert(!Authors.partsMatch("Ludwig van Beethoven", "Jane", "Doe"))
  }

  test("sort key puts the family name first") {
    assertEquals(Authors.sortKey("Austen, Jane"), ("austen", "jane"))
    assertEquals(Authors.sortKey("Jane Austen"), ("austen", "jane"))
    assertEquals(Authors.sortKey("Homer"), ("homer", ""))
    assertEquals(Authors.sortKey(""), ("", ""))
  }

  test("sort key prefers a stored family name over its heuristic") {
    assertEquals(Authors.sortKey("Ludwig van Beethoven"), ("beethoven", "ludwig van"))
    assertEquals(
      Authors.sortKey("Ludwig van Beethoven", Some("Ludwig"), Some("van Beethoven")),
      ("van beethoven", "ludwig")
    )
  }

  test("a repeated credit keeps the first stated name parts") {
    val parts = List(
      Some(AuthorParts(Some("Ludwig"), Some("van Beethoven"))),
      Some(AuthorParts(Some("Ludwig van"), Some("Beethoven")))
    )
    assertEquals(
      Authors.foldAuthorNames(List("Ludwig van Beethoven", "Ludwig van Beethoven"), parts),
      List(("Ludwig van Beethoven", Some("Ludwig"), Some("van Beethoven")))
    )
  }
}
