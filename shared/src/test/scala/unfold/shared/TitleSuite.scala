package unfold.shared

import munit.FunSuite

class TitleSuite extends FunSuite {
  test("the shared rule splits only what it can") {
    val cases = List(
      (
        "A History of England in 100 Places: From Stonehenge to the Gherkin",
        "A History of England in 100 Places",
        Some("From Stonehenge to the Gherkin")
      ),
      ("The Spy in the Archive \u2014 A Novel", "The Spy in the Archive", Some("A Novel")),
      ("The Spy in the Archive \u2013 A Novel", "The Spy in the Archive", Some("A Novel")),
      ("The Spy in the Archive - A Novel", "The Spy in the Archive", Some("A Novel")),
      ("  The  Last  King :   A Life ", "The Last King", Some("A Life")),
      ("Dune Messiah", "Dune Messiah", None),
      ("Piranesi", "Piranesi", None),
      ("Re: Zero", "Re: Zero", None),
      ("10:04", "10:04", None),
      ("Spider-Man", "Spider-Man", None),
      ("Colon:", "Colon:", None)
    )
    cases.foreach { case (raw, title, subtitle) =>
      assertEquals(Title.splitTitleParts(Some(raw)), (title, subtitle), raw)
    }
  }

  test("a provider subtitle is used as given")(
    assertEquals(
      Title.splitTitleParts(
        Some("The Spy and the Traitor"),
        Some("The Greatest Espionage Story of the Cold War")
      ),
      ("The Spy and the Traitor", Some("The Greatest Espionage Story of the Cold War"))
    )
  )

  test("a blank provider subtitle falls back to the split rule")(
    assertEquals(Title.splitTitleParts(Some("Piranesi: A Novel"), Some("   ")), ("Piranesi", Some("A Novel")))
  )

  test("a missing provider subtitle falls back to the split rule")(
    assertEquals(Title.splitTitleParts(Some("Piranesi: A Novel"), None), ("Piranesi", Some("A Novel")))
  )

  test("a subtitle repeated inside the title is held once") {
    assertEquals(Title.normaliseTitlePair(Some("Piranesi: A Novel"), Some("A Novel")), ("Piranesi", Some("A Novel")))
    assertEquals(Title.normaliseTitlePair(Some("Piranesi - A Novel"), Some("A Novel")), ("Piranesi", Some("A Novel")))
    assertEquals(
      Title.normaliseTitlePair(Some("Piranesi: A Novel"), Some("A Memoir")),
      ("Piranesi: A Novel", Some("A Memoir"))
    )
    assertEquals(Title.normaliseTitlePair(Some("Re: Zero"), Some("Zero")), ("Re: Zero", Some("Zero")))
  }

  test("an edited pair is stored as typed") {
    assertEquals(
      Title.normaliseTitlePair(Some("Foo Bar: Baz"), None, inferSubtitle = false),
      ("Foo Bar: Baz", None)
    )
    assertEquals(
      Title.normaliseTitlePair(Some("Foo Bar: Baz"), Some(""), inferSubtitle = false),
      ("Foo Bar: Baz", None)
    )
    assertEquals(
      Title.normaliseTitlePair(Some("Piranesi: A Novel"), Some("A Novel"), inferSubtitle = false),
      ("Piranesi", Some("A Novel"))
    )
    assertEquals(
      Title.normaliseTitlePair(Some("Re: Zero"), Some("Zero"), inferSubtitle = false),
      ("Re: Zero", Some("Zero"))
    )
  }

  test("the full title recombines the parts for export and the log") {
    assertEquals(Title.fullTitle(Some("Piranesi"), Some("A Novel")), "Piranesi: A Novel")
    assertEquals(Title.fullTitle(Some("Piranesi"), None), "Piranesi")
    assertEquals(Title.fullTitle(Some(""), Some("A Novel")), "")
  }

  test("a provider title is tidied without changing what it names") {
    val cases = List(
      ("  The  last english king. ", "The Last English King"),
      ("SCHEME FOR FULL EMPLOYMENT.", "Scheme for Full Employment"),
      ("king and the christmas tree", "King and the Christmas Tree"),
      ("The Lord of the Rings", "The Lord of the Rings"),
      ("U.S.A.", "U.S.A."),
      ("iPhone", "iPhone"),
      ("1984", "1984"),
      ("Spider-Man", "Spider-Man"),
      ("A History of England &amp; Wales.", "A History of England & Wales"),
      ("dune: the sequel", "Dune: The Sequel"),
      ("the spy \u2014 a novel", "The Spy \u2014 A Novel"),
      ("the spy (a novel)", "The Spy (A Novel)"),
      ("THE MAN (OF THE YEAR)", "The Man (Of the Year)"),
      ("the spy \"a novel\"", "The Spy \"A Novel\""),
      ("The Last King!", "The Last King!"),
      ("Wait for it...", "Wait for It..."),
      ("A GUIDE FOR THE BBC", "A Guide for the BBC"),
      ("AN UNEXPECTED JOURNEY", "An Unexpected Journey"),
      ("IT ENDS WITH US", "It Ends with Us"),
      ("WHERE WE ARE GOING", "Where We Are Going"),
      ("THE CIA FILES", "The CIA Files"),
      ("WORLD WAR III", "World War III"),
      ("Martin Luther King Jr.", "Martin Luther King Jr."),
      ("Acme Inc.", "Acme Inc."),
      ("Collected Poems Vol.", "Collected Poems Vol."),
      ("U.S.", "U.S."),
      ("U.K.", "U.K."),
      ("A History of the U.S.", "A History of the U.S.")
    )
    cases.foreach { case (raw, expected) =>
      assertEquals(Title.normaliseProviderTitle(Some(raw)), Some(expected), raw)
    }
  }

  test("a missing provider title stays missing") {
    assertEquals(Title.normaliseProviderTitle(None), None)
    assertEquals(Title.normaliseProviderTitle(Some("   ")), Some(""))
  }
}
