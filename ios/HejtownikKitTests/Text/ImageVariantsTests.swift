import Testing
@testable import HejtownikKit

struct ImageVariantsTests {
    let avatar = ["100x100": "https://cdn/100.jpg", "250x250": "https://cdn/250.jpg"]
    let post = ["250x250": "https://cdn/s.jpg", "500x500": "https://cdn/m.jpg", "1200x900": "https://cdn/l.jpg"]

    @Test func picksTheNarrowestVariantThatIsWideEnough() {
        #expect(ImageVariants.best(in: avatar, minWidth: 128) == "https://cdn/250.jpg")
        #expect(ImageVariants.best(in: post, minWidth: 720) == "https://cdn/l.jpg")
        #expect(ImageVariants.best(in: post, minWidth: 300) == "https://cdn/m.jpg")
    }

    @Test func fallsBackToTheWidestWhenNothingIsWideEnough() {
        #expect(ImageVariants.best(in: avatar, minWidth: 1000) == "https://cdn/250.jpg")
    }

    @Test func smallestAndLargest() {
        #expect(ImageVariants.smallest(in: post) == "https://cdn/s.jpg")
        #expect(ImageVariants.largest(in: post) == "https://cdn/l.jpg")
    }

    @Test func keysThatAreNotSizesOnlyCountWhenThereIsNothingElse() {
        #expect(ImageVariants.best(in: ["original": "https://cdn/o.jpg"], minWidth: 1) == "https://cdn/o.jpg")
        #expect(ImageVariants.best(in: ["original": "https://cdn/o.jpg", "100x100": "https://cdn/100.jpg"], minWidth: 1) == "https://cdn/100.jpg")
        #expect(ImageVariants.best(in: [:], minWidth: 1) == nil)
    }
}
